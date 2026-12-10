package com.example.translator.dto;

import com.example.translator.entity.ChatRoom;
import java.time.Instant;
import java.util.UUID;

public record RoomResponse(UUID id, String name, Instant createdAt, int memberCount) {
    public static RoomResponse from(ChatRoom room) {
        return new RoomResponse(room.getId(), room.getName(), room.getCreatedAt(), room.getMembers().size());
    }
}
