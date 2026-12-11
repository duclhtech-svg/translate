package com.example.translator.service;

import com.example.translator.dto.ChatMessagePayload;
import com.example.translator.entity.AppUser;
import com.example.translator.entity.ChatRoom;
import java.util.List;
import java.util.UUID;

public interface ChatService {
    ChatRoom createRoom(String name, AppUser creator);
    List<ChatRoom> listRooms(AppUser user);
    List<ChatRoom> discoverRooms();
    ChatRoom joinRoom(UUID roomId, AppUser user);
    ChatRoom getMemberRoom(UUID roomId, AppUser user);
    List<ChatMessagePayload> recentMessages(UUID roomId, AppUser user);
    ChatMessagePayload sendMessage(UUID roomId, AppUser sender, String content, boolean translateForRecipients);

    default ChatMessagePayload sendMessage(UUID roomId, AppUser sender, String content,
                                           boolean translateForRecipients, String explicitSourceLanguage) {
        return sendMessage(roomId, sender, content, translateForRecipients);
    }
}
