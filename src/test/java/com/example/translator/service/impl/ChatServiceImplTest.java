package com.example.translator.service.impl;

import com.example.translator.config.ChatProperties;
import com.example.translator.dto.ChatMessagePayload;
import com.example.translator.entity.AppUser;
import com.example.translator.entity.ChatMessage;
import com.example.translator.entity.ChatRoom;
import com.example.translator.repository.ChatMessageRepository;
import com.example.translator.repository.ChatRoomRepository;
import com.example.translator.service.ChatTranslationEngine;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Duration;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ChatServiceImplTest {
    private final UUID roomId = UUID.randomUUID();
    private final UUID senderId = UUID.randomUUID();
    private ChatRoom room;
    private AppUser sender;
    private ChatRoomRepository rooms;
    private ChatMessageRepository messages;
    private ChatTranslationEngine engine;
    private StringRedisTemplate redis;
    private ValueOperations<String, String> values;
    private ChatServiceImpl service;
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        sender = user(senderId, "sender@example.test", "Sender", "en");
        room = new ChatRoom("Room", sender);
        ReflectionTestUtils.setField(room, "id", roomId);
        room.addMember(user(UUID.randomUUID(), "one@example.test", "One", "vi"));
        room.addMember(user(UUID.randomUUID(), "two@example.test", "Two", "VI"));
        room.addMember(user(UUID.randomUUID(), "three@example.test", "Three", "en"));

        rooms = mock(ChatRoomRepository.class);
        messages = mock(ChatMessageRepository.class);
        engine = mock(ChatTranslationEngine.class);
        values = mock(ValueOperations.class);
        redis = new StringRedisTemplate() {
            @Override
            public ValueOperations<String, String> opsForValue() {
                return values;
            }

            @Override
            public Long convertAndSend(String channel, Object message) {
                return 1L;
            }
        };
        when(rooms.findByIdAndMembers_Id(roomId, senderId)).thenReturn(Optional.of(room));
        ChatProperties properties = new ChatProperties();
        service = new ChatServiceImpl(rooms, messages, engine, redis, new ChannelTopic("translator:chat-events"),
                objectMapper, properties, directExecutor(), new TestTransactionManager());
    }

    @Test
    void returnsCachedMessagesWithoutQueryingDatabase() throws Exception {
        ChatMessagePayload cachedMessage = new ChatMessagePayload(UUID.randomUUID(), roomId, senderId, "Sender",
                "cached", java.util.Map.of(), java.time.Instant.now());
        when(values.get("translator:chat:recent:" + roomId))
                .thenReturn(objectMapper.writeValueAsString(List.of(cachedMessage)));

        assertEquals(List.of(cachedMessage), service.recentMessages(roomId, sender));
        verifyNoInteractions(messages);
    }

    @Test
    void fallsBackToDatabaseWhenRedisReadAndCacheWriteFail() {
        when(values.get("translator:chat:recent:" + roomId))
                .thenThrow(new RedisConnectionFailureException("Redis unavailable"));
        ChatMessage message = new ChatMessage(room, sender, "database history");
        ReflectionTestUtils.setField(message, "id", UUID.randomUUID());
        when(messages.findTop50ByRoom_IdOrderBySentAtDesc(roomId)).thenReturn(List.of(message));
        doThrow(new IllegalStateException("Redis unavailable"))
                .when(values).set(anyString(), anyString(), any(Duration.class));

        assertEquals("database history", service.recentMessages(roomId, sender).get(0).content());
        verify(messages).findTop50ByRoom_IdOrderBySentAtDesc(roomId);
    }

    @Test
    void translatesOnlyDistinctRecipientLanguagesAndKeepsOriginalOnTranslationFailure() {
        when(engine.translate("hello", "en", "vi")).thenThrow(new IllegalStateException("translator unavailable"));
        AtomicReference<ChatMessage> saved = new AtomicReference<>();
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> {
            ChatMessage message = invocation.getArgument(0);
            ReflectionTestUtils.setField(message, "id", UUID.randomUUID());
            saved.set(message);
            return message;
        });
        when(messages.findTop50ByRoom_IdOrderBySentAtDesc(roomId)).thenAnswer(invocation ->
                saved.get() == null ? List.of() : List.of(saved.get()));

        ChatMessagePayload payload = service.sendMessage(roomId, sender, "hello", true);

        assertEquals("hello", payload.content());
        assertTrue(payload.translations().isEmpty());
        verify(engine, times(1)).translate("hello", "en", "vi");
        verify(engine, never()).translate("hello", "en", "en");
        assertNotNull(saved.get());
    }

    @Test
    void translatesExplicitSourceLanguageForSenderPreferredLanguageInRoomChat() {
        AppUser vietnameseSender = user(senderId, "vn@example.test", "VN Sender", "vi");
        ChatRoom mixedRoom = new ChatRoom("Mixed Room", vietnameseSender);
        ReflectionTestUtils.setField(mixedRoom, "id", roomId);
        when(rooms.findByIdAndMembers_Id(roomId, senderId)).thenReturn(Optional.of(mixedRoom));
        when(engine.translate("こんにちは", "ja", "vi")).thenReturn("Xin chào");
        AtomicReference<ChatMessage> saved = new AtomicReference<>();
        when(messages.save(any(ChatMessage.class))).thenAnswer(invocation -> {
            ChatMessage message = invocation.getArgument(0);
            ReflectionTestUtils.setField(message, "id", UUID.randomUUID());
            saved.set(message);
            return message;
        });
        when(messages.findTop50ByRoom_IdOrderBySentAtDesc(roomId)).thenAnswer(invocation ->
                saved.get() == null ? List.of() : List.of(saved.get()));

        ChatMessagePayload payload = service.sendMessage(roomId, vietnameseSender, "こんにちは", true, "ja");

        assertEquals("こんにちは", payload.content());
        assertEquals("Xin chào", payload.translations().get("vi"));
        verify(engine, times(1)).translate("こんにちは", "ja", "vi");
    }

    private static AppUser user(UUID id, String email, String name, String language) {
        AppUser user = new AppUser(email, name, "hash");
        ReflectionTestUtils.setField(user, "id", id);
        user.setPreferredLanguage(language);
        return user;
    }

    private static Executor directExecutor() {
        return Runnable::run;
    }

    private static class TestTransactionManager implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            TransactionSynchronizationManager.initSynchronization();
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
            try {
                for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                    synchronization.beforeCommit(false);
                }
                for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                    synchronization.beforeCompletion();
                }
                for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                    synchronization.afterCommit();
                }
                for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                    synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
                }
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }

        @Override
        public void rollback(TransactionStatus status) {
            try {
                for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                    synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
                }
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
            }
        }
    }
}
