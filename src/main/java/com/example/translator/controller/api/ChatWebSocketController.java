package com.example.translator.controller.api;

import com.example.translator.dto.ChatMessagePayload;
import com.example.translator.dto.ChatMessageRequest;
import com.example.translator.dto.ChatTypingPayload;
import com.example.translator.dto.ChatTypingRequest;
import com.example.translator.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Controller;
import java.security.Principal;
import java.util.UUID;

@Controller
public class ChatWebSocketController {
    private final ChatService chat;
    private final CurrentUserResolver currentUser;
    private final SimpMessagingTemplate messaging;

    public ChatWebSocketController(ChatService chat, CurrentUserResolver currentUser, SimpMessagingTemplate messaging) {
        this.chat = chat;
        this.currentUser = currentUser;
        this.messaging = messaging;
    }

    @MessageMapping("/rooms/{roomId}/send")
    public void send(@DestinationVariable UUID roomId, @Valid ChatMessageRequest request, Principal principal) {
        chat.sendMessage(roomId, currentUser.get(principal.getName()), request.content(), request.sourceLanguage(),
                request.targetLanguage(), request.translateForRecipients());
    }

    @MessageMapping("/rooms/{roomId}/typing")
    public void typing(@DestinationVariable UUID roomId, ChatTypingRequest request, Principal principal) {
        var sender = currentUser.get(principal.getName());
        chat.getMemberRoom(roomId, sender);
        messaging.convertAndSend("/topic/rooms/" + roomId,
                new ChatTypingPayload("typing", sender.getId(), sender.getDisplayName(), request.typing()));
    }
}
