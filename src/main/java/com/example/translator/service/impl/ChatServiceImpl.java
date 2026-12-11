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
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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
    private final Executor translationExecutor;
    private final TransactionTemplate readTransaction;
    private final TransactionTemplate writeTransaction;

    public ChatServiceImpl(ChatRoomRepository rooms, ChatMessageRepository messages,
                           ChatTranslationEngine translationEngine, StringRedisTemplate redis, ChannelTopic chatTopic,
                           ObjectMapper objectMapper, ChatProperties properties,
                           @Qualifier("translationExecutor") Executor translationExecutor,
                           PlatformTransactionManager transactionManager) {
        this.rooms = rooms;
        this.messages = messages;
        this.translationEngine = translationEngine;
        this.redis = redis;
        this.chatTopic = chatTopic;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.translationExecutor = translationExecutor;
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
        this.writeTransaction = new TransactionTemplate(transactionManager);
    }

    @Override
    @Transactional
    public ChatRoom createRoom(String name, AppUser creator) {
        return rooms.save(new ChatRoom(name, creator));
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
        room.addMember(user);
        return rooms.save(room);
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
            if (cached != null) {
                List<ChatMessagePayload> cachedMessages = objectMapper.readValue(cached, new TypeReference<>() {});
                if (cachedMessages == null) throw new IllegalStateException("Chat cache did not contain a message list");
                return cachedMessages;
            }
        } catch (Exception exception) {
            log.warn("Could not read recent chat cache for room {}; loading from MySQL", roomId, exception);
        }
        List<ChatMessagePayload> history = historyFromDatabase(roomId);
        try {
            cache(history, cacheKey);
        } catch (BusinessException exception) {
            log.warn("Could not repopulate recent chat cache for room {}", roomId, exception);
        }
        return history;
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ChatMessagePayload sendMessage(UUID roomId, AppUser sender, String content, boolean translateForRecipients) {
        return sendMessage(roomId, sender, content, translateForRecipients, null);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public ChatMessagePayload sendMessage(UUID roomId, AppUser sender, String content,
                                          boolean translateForRecipients, String explicitSourceLanguage) {
        String normalized = content == null ? "" : content.trim();
        if (normalized.isEmpty() || normalized.length() > 4000) throw new BusinessException("Message must contain 1 to 4000 characters");
        boolean hasExplicitSource = explicitSourceLanguage != null
                && !explicitSourceLanguage.isBlank()
                && !"auto".equalsIgnoreCase(explicitSourceLanguage.trim());
        SendContext context = Objects.requireNonNull(readTransaction.execute(status -> {
            ChatRoom room = getMemberRoom(roomId, sender);
            String sourceLanguage = hasExplicitSource
                    ? explicitSourceLanguage.trim().toLowerCase(Locale.ROOT)
                    : sender.getPreferredLanguage();
            LinkedHashSet<String> targets = new LinkedHashSet<>();
            if (translateForRecipients || properties.isTranslateByDefault()) {
                room.getMembers().stream()
                        .filter(member -> hasExplicitSource || !member.getId().equals(sender.getId()))
                        .map(AppUser::getPreferredLanguage)
                        .filter(Objects::nonNull)
                        .map(String::trim)
                        .filter(language -> !language.isEmpty())
                        .filter(language -> !language.equalsIgnoreCase(sourceLanguage))
                        .map(language -> language.toLowerCase(Locale.ROOT))
                        .forEach(targets::add);
            }
            return new SendContext(sourceLanguage, List.copyOf(targets));
        }));
        Map<String, String> translations = translateForRecipients
                || properties.isTranslateByDefault()
                ? translateOutsideTransaction(normalized, context.sourceLanguage(), context.targetLanguages())
                : Map.of();

        return Objects.requireNonNull(writeTransaction.execute(status -> {
            ChatRoom room = getMemberRoom(roomId, sender);
            ChatMessage message = new ChatMessage(room, sender, normalized);
            try {
                if (!translations.isEmpty()) {
                    message.setTranslationsJson(objectMapper.writeValueAsString(translations));
                }
            } catch (Exception exception) {
                throw new BusinessException("Could not serialize message translations", exception);
            }
            message = messages.save(message);
            ChatMessagePayload payload = toPayload(message);
            String key = cacheKey(roomId);
            try {
                int keep = Math.max(1, properties.getRecentMessageLimit());
                List<ChatMessagePayload> updated = historyFromDatabase(roomId);
                if (updated.size() > keep) updated = updated.subList(updated.size() - keep, updated.size());
                String event = objectMapper.writeValueAsString(payload);
                List<ChatMessagePayload> cacheSnapshot = updated;
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        try {
                            cache(cacheSnapshot, key);
                        } catch (BusinessException exception) {
                            log.warn("Could not update chat cache for room {}", roomId, exception);
                        }
                        try {
                            redis.convertAndSend(chatTopic.getTopic(), event);
                        } catch (Exception exception) {
                            log.warn("Could not publish chat message {} after commit", payload.id(), exception);
                        }
                    }
                });
            } catch (Exception exception) {
                throw new BusinessException("Could not prepare chat message for publishing", exception);
            }
            return payload;
        }));
    }

    private Map<String, String> translateOutsideTransaction(String content, String sourceLanguage,
                                                             List<String> targetLanguages) {
        Map<String, CompletableFuture<String>> translations = new LinkedHashMap<>();
        for (String targetLanguage : targetLanguages) {
            try {
                CompletableFuture<String> future = CompletableFuture.supplyAsync(
                        () -> translationEngine.translate(content, sourceLanguage, targetLanguage), translationExecutor);
                future.whenComplete((translation, exception) -> {
                    if (exception != null) {
                        log.warn("Chat translation failed for target language {}", targetLanguage, exception);
                    }
                });
                translations.put(targetLanguage, future);
            } catch (RuntimeException exception) {
                log.warn("Could not schedule chat translation for target language {}", targetLanguage, exception);
            }
        }
        if (translations.isEmpty()) return Map.of();

        CompletableFuture<Void> allTranslations = CompletableFuture.allOf(
                translations.values().toArray(CompletableFuture[]::new));
        try {
            allTranslations.handle((ignored, exception) -> null).get(4, TimeUnit.SECONDS);
        } catch (TimeoutException exception) {
            log.warn("Chat translations exceeded the 4 second deadline; using completed translations");
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while waiting for chat translations; using completed translations");
        } catch (Exception exception) {
            log.warn("Could not wait for chat translations; using completed translations", exception);
        }

        Map<String, String> completed = new LinkedHashMap<>();
        translations.forEach((language, future) -> {
            if (!future.isDone()) {
                future.cancel(true);
                return;
            }
            try {
                String translated = future.getNow(null);
                if (translated != null && !translated.isBlank()) completed.put(language, translated);
            } catch (RuntimeException exception) {
                log.warn("Ignoring failed chat translation for target language {}", language, exception);
            }
        });
        return completed;
    }

    private List<ChatMessagePayload> historyFromDatabase(UUID roomId) {
        return messages.findTop50ByRoom_IdOrderBySentAtDesc(roomId).stream()
                .sorted(Comparator.comparing(ChatMessage::getSentAt)).map(this::toPayload).toList();
    }

    private record SendContext(String sourceLanguage, List<String> targetLanguages) {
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
                message.getSender().getDisplayName(), message.getContent(), translations, message.getSentAt());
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
