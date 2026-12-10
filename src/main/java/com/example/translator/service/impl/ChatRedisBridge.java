package com.example.translator.service.impl;

import com.example.translator.dto.ChatMessagePayload;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
public class ChatRedisBridge implements MessageListener {
    private static final Logger log = LoggerFactory.getLogger(ChatRedisBridge.class);
    private final ObjectMapper objectMapper;
    private final SimpMessagingTemplate messagingTemplate;

    public ChatRedisBridge(ObjectMapper objectMapper, SimpMessagingTemplate messagingTemplate) {
        this.objectMapper = objectMapper;
        this.messagingTemplate = messagingTemplate;
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        try {
            ChatMessagePayload payload = objectMapper.readValue(message.getBody(), ChatMessagePayload.class);
            messagingTemplate.convertAndSend("/topic/rooms/" + payload.roomId(), payload);
        } catch (Exception exception) {
            log.error("Could not relay Redis chat event", exception);
        }
    }
}
