package com.example.translator.service.impl;

import com.example.translator.config.ChatProperties;
import com.example.translator.dto.ChatMessagePayload;
import com.example.translator.entity.AppUser;
import com.example.translator.entity.ChatMessage;
import com.example.translator.entity.ChatRoom;
import com.example.translator.exception.BusinessException;
import com.example.translator.exception.ResourceNotFoundException;
import com.example.translator.repository.ChatMessageRepository;
import com.example.translator.repository.ChatRoomRepository;
import com.example.translator.service.ChatService;
import com.example.translator.service.ChatTranslationEngine;
import com.example.translator.util.LanguageCatalog;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Duration;
import java.util.*;

@Service
public class ChatServiceImpl implements ChatService {
    private static final Logger log = LoggerFactory.getLogger(ChatServiceImpl.class);
    private final ChatRoomRepository rooms;
    private final ChatMessageRepository messages;
    private final ChatTranslationEngine translationEngine;
    private final StringRedisTemplate redis;
    private final ChannelTopic chatTopic;
    private final ObjectMapper objectMapper;
    private final ChatProperties properties;

    public ChatServiceImpl(ChatRoomRepository rooms, ChatMessageRepository messages,
                           ChatTranslationEngine translationEngine, StringRedisTemplate redis, ChannelTopic chatTopic,
                           ObjectMapper objectMapper, ChatProperties properties) {
        this.rooms = rooms;
        this.messages = messages;
        this.translationEngine = translationEngine;
        this.redis = redis;
        this.chatTopic = chatTopic;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @Override
    @Transactional
    public ChatRoom createRoom(String name, AppUser creator, String languageA, String languageB) {
        String normalizedA = normalizeRoomLanguage(languageA);
        String normalizedB = normalizeRoomLanguage(languageB);
        if (normalizedA.equals(normalizedB)) throw new BusinessException("Choose two different room languages");
        return rooms.save(new ChatRoom(name, creator, normalizedA, normalizedB));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatRoom> listRooms(AppUser user) {
        return rooms.findDistinctByMembers_IdOrderByCreatedAtDesc(user.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatRoom> discoverRooms() {
        return rooms.findAllByOrderByCreatedAtDesc();
    }

    @Override
    @Transactional
    public ChatRoom joinRoom(UUID roomId, AppUser user) {
        ChatRoom room = rooms.findById(roomId).orElseThrow(() -> new ResourceNotFoundException("Chat room not found"));
        if (!room.hasMember(user.getId()) && room.getMembers().size() >= 2) {
            throw new BusinessException("This room already has two members");
        }
        if (room.getMembers().isEmpty()) room.assignLanguageAUser(user);
        room.addMember(user);
        return rooms.save(room);
    }

    @Override
    @Transactional
    public void leaveRoom(UUID roomId, AppUser user) {
        ChatRoom room = getMemberRoom(roomId, user);
        boolean languageAUserLeaving = room.getLanguageAUser().getId().equals(user.getId());
        room.removeMember(user.getId());
        if (languageAUserLeaving && !room.getMembers().isEmpty()) {
            room.promoteAndReverseLanguages(room.getMembers().iterator().next());
        }
        rooms.save(room);
    }

    @Override
    @Transactional(readOnly = true)
    public ChatRoom getMemberRoom(UUID roomId, AppUser user) {
        return rooms.findByIdAndMembers_Id(roomId, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Chat room not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ChatMessagePayload> recentMessages(UUID roomId, AppUser user) {
        getMemberRoom(roomId, user);
        String cacheKey = cacheKey(roomId);
        try {
            String cached = redis.opsForValue().get(cacheKey);
            if (cached != null) return objectMapper.readValue(cached, new TypeReference<>() {});
        } catch (Exception exception) {
            throw new BusinessException("Could not read recent chat cache", exception);
        }
        List<ChatMessagePayload> history = messages.findTop50ByRoom_IdOrderBySentAtDesc(roomId).stream()
                .sorted(Comparator.comparing(ChatMessage::getSentAt)).map(this::toPayload).toList();
        cache(history, cacheKey);
        return history;
    }

    @Override
    @Transactional
    public ChatMessagePayload sendMessage(UUID roomId, AppUser sender, String content, String sourceLanguage,
                                          String targetLanguage, boolean translateForRecipients) {
        ChatRoom room = getMemberRoom(roomId, sender);
        String normalized = content == null ? "" : content.trim();
        if (normalized.isEmpty() || normalized.length() > 4000) throw new BusinessException("Message must contain 1 to 4000 characters");
        String defaultSource = room.getLanguageForMember(sender.getId());
        String defaultTarget = room.getOtherLanguageForMember(sender.getId());
        String originalLanguage = normalizeRoomLanguage(sourceLanguage, defaultSource);
        String translationLanguage = normalizeRoomLanguage(targetLanguage, defaultTarget);
        if (!isRoomLanguagePair(room, originalLanguage, translationLanguage)) {
            throw new BusinessException("Message languages must match this room's language pair");
        }
        ChatMessage message = messages.save(new ChatMessage(room, sender, normalized, originalLanguage));
        if (translateForRecipients || properties.isTranslateByDefault()) {
            Map<String, String> translations = new LinkedHashMap<>();
            boolean hasRecipient = room.getMembers().stream().anyMatch(member -> !member.getId().equals(sender.getId()));
            if (hasRecipient && !translationLanguage.equals(originalLanguage)) {
                translations.put(translationLanguage,
                        translationEngine.translate(normalized, originalLanguage, translationLanguage));
            }
            try {
                message.setTranslationsJson(objectMapper.writeValueAsString(translations));
            } catch (Exception exception) {
                throw new BusinessException("Could not serialize message translations", exception);
            }
        }
        ChatMessagePayload payload = toPayload(message);
        String key = cacheKey(roomId);
        try {
            int keep = Math.max(1, properties.getRecentMessageLimit());
            List<ChatMessagePayload> updated = messages.findTop50ByRoom_IdOrderBySentAtDesc(roomId).stream()
                    .sorted(Comparator.comparing(ChatMessage::getSentAt)).map(this::toPayload).toList();
            if (updated.size() > keep) updated = updated.subList(updated.size() - keep, updated.size());
            String event = objectMapper.writeValueAsString(payload);
            List<ChatMessagePayload> cacheSnapshot = updated;
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        cache(cacheSnapshot, key);
                    } catch (Exception exception) {
                        log.error("Could not update chat cache for room {}", roomId, exception);
                    }
                    try {
                        redis.convertAndSend(chatTopic.getTopic(), event);
                    } catch (Exception exception) {
                        log.error("Could not publish chat message {} after commit", payload.id(), exception);
                    }
                }
            });
        } catch (Exception exception) {
            throw new BusinessException("Could not prepare chat message for publishing", exception);
        }
        return payload;
    }

    private ChatMessagePayload toPayload(ChatMessage message) {
        Map<String, String> translations = Map.of();
        try {
            if (message.getTranslationsJson() != null && !message.getTranslationsJson().isBlank()) {
                translations = objectMapper.readValue(message.getTranslationsJson(), new TypeReference<>() {});
            }
        } catch (Exception exception) {
            throw new BusinessException("Could not read message translations", exception);
        }
        return new ChatMessagePayload(message.getId(), message.getRoom().getId(), message.getSender().getId(),
                message.getSender().getDisplayName(), message.getContent(), message.getOriginalLanguage(),
                translations, message.getSentAt());
    }

    private String normalizeRoomLanguage(String language) {
        if (language == null || language.isBlank()) throw new BusinessException("Choose a supported room language");
        String normalized = language.trim();
        normalized = normalized.replace('_', '-').toLowerCase(Locale.ROOT);
        if (!LanguageCatalog.supports(normalized)) throw new BusinessException("Choose a supported room language");
        return normalized;
    }

    private String normalizeRoomLanguage(String language, String fallback) {
        return normalizeRoomLanguage(language == null || language.isBlank() ? fallback : language);
    }

    private boolean isRoomLanguagePair(ChatRoom room, String first, String second) {
        return (first.equals(room.getLanguageA()) && second.equals(room.getLanguageB()))
                || (first.equals(room.getLanguageB()) && second.equals(room.getLanguageA()));
    }

    private void cache(List<ChatMessagePayload> payloads, String key) {
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(payloads), Duration.ofHours(1));
        } catch (Exception exception) {
            throw new BusinessException("Could not update recent chat cache", exception);
        }
    }

    private String cacheKey(UUID roomId) { return "translator:chat:recent:" + roomId; }
}
