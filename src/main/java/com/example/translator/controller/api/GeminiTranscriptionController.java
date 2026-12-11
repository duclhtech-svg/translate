package com.example.translator.controller.api;

import com.example.translator.dto.GeminiTranscriptionRequest;
import com.example.translator.service.ChatService;
import com.example.translator.service.impl.GeminiTranscriptionService;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;
import java.security.Principal;
import java.util.Base64;
import java.util.UUID;

@Controller
public class GeminiTranscriptionController {
    private static final int MAX_AUDIO_BASE64_LENGTH = 16_000;

    private final ChatService chat;
    private final CurrentUserResolver currentUser;
    private final GeminiTranscriptionService transcription;

    public GeminiTranscriptionController(ChatService chat, CurrentUserResolver currentUser,
                                         GeminiTranscriptionService transcription) {
        this.chat = chat;
        this.currentUser = currentUser;
        this.transcription = transcription;
    }

    @MessageMapping("/rooms/{roomId}/gemini-stt")
    public void transcribe(@DestinationVariable UUID roomId, GeminiTranscriptionRequest request,
                           Principal principal, SimpMessageHeaderAccessor accessor) {
        if (request == null) throw new IllegalArgumentException("Invalid Gemini transcription request");
        if (principal == null || accessor == null || accessor.getSessionId() == null) {
            throw new IllegalArgumentException("Authenticated chat session required");
        }
        String sessionId = accessor.getSessionId();
        switch (request.type() == null ? "" : request.type()) {
            case "start" -> {
                chat.getMemberRoom(roomId, currentUser.get(principal.getName()));
                transcription.start(sessionId, roomId, principal.getName());
            }
            case "audio" -> {
                if (request.audio() == null || request.audio().length() > MAX_AUDIO_BASE64_LENGTH) {
                    throw new IllegalArgumentException("Invalid audio chunk");
                }
                byte[] audio;
                try {
                    audio = Base64.getDecoder().decode(request.audio());
                } catch (IllegalArgumentException exception) {
                    throw new IllegalArgumentException("Invalid audio chunk", exception);
                }
                transcription.sendAudio(sessionId, roomId, principal.getName(), audio);
            }
            case "stop" -> transcription.stop(sessionId, roomId, principal.getName());
            default -> throw new IllegalArgumentException("Unsupported Gemini transcription action");
        }
    }
}
