package com.example.translator.service.impl;

import com.example.translator.config.GeminiProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GeminiTranscriptionServiceTest {
    @Test
    void reportsMissingConfigurationWithoutOpeningAnUpstreamConnection() {
        GeminiProperties properties = new GeminiProperties();
        AtomicReference<Message<?>> sentMessage = new AtomicReference<>();
        MessageChannel channel = new MessageChannel() {
            @Override
            public boolean send(Message<?> message) {
                sentMessage.set(message);
                return true;
            }

            @Override
            public boolean send(Message<?> message, long timeout) {
                sentMessage.set(message);
                return true;
            }
        };
        SimpMessagingTemplate messaging = new SimpMessagingTemplate(channel);
        GeminiTranscriptionService service =
                new GeminiTranscriptionService(properties, new ObjectMapper(), messaging);

        service.start("stomp-session", UUID.randomUUID(), "user@example.com");

        assertEquals(Map.of(
                "type", "error",
                "message", "Gemini STT is not configured on the server."
        ), sentMessage.get().getPayload());
    }

    @Test
    void ignoresAudioAfterItsUpstreamSessionHasClosed() {
        AtomicReference<Message<?>> sentMessage = new AtomicReference<>();
        MessageChannel channel = new MessageChannel() {
            @Override
            public boolean send(Message<?> message) {
                sentMessage.set(message);
                return true;
            }

            @Override
            public boolean send(Message<?> message, long timeout) {
                sentMessage.set(message);
                return true;
            }
        };
        GeminiTranscriptionService service =
                new GeminiTranscriptionService(new GeminiProperties(), new ObjectMapper(),
                        new SimpMessagingTemplate(channel));

        service.sendAudio("closed-session", UUID.randomUUID(), "user@example.com", new byte[]{1});

        assertNull(sentMessage.get());
    }
}
