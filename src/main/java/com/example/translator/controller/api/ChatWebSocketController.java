package com.example.translator.controller.api;

import com.example.translator.dto.ChatMessagePayload;
import com.example.translator.dto.ChatMessageRequest;
import com.example.translator.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.stereotype.Controller;
import java.security.Principal;
import java.util.UUID;

@Controller
public class ChatWebSocketController {
    private final ChatService chat;
    private final CurrentUserResolver currentUser;

    public ChatWebSocketController(ChatService chat, CurrentUserResolver currentUser) {
        this.chat = chat;
        this.currentUser = currentUser;
    }

    @MessageMapping("/rooms/{roomId}/send")
    public void send(@DestinationVariable UUID roomId, @Valid ChatMessageRequest request, Principal principal) {
        chat.sendMessage(roomId, currentUser.get(principal.getName()), request.content(), request.translateForRecipients());
    }
}
