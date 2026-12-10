package com.example.translator.service.impl;

import com.example.translator.config.LiveKitProperties;
import com.example.translator.entity.AppUser;
import com.example.translator.entity.ChatRoom;
import com.example.translator.exception.BusinessException;
import com.example.translator.repository.ChatRoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LiveKitServiceImplTest {
    private final UUID userId = UUID.randomUUID();
    private final UUID roomId = UUID.randomUUID();
    private ChatRoomRepository rooms;
    private AppUser user;
    private LiveKitServiceImpl service;

    @BeforeEach
    void setUp() {
        rooms = mock(ChatRoomRepository.class);
        user = new AppUser("member@example.test", "Member", "hash");
        ReflectionTestUtils.setField(user, "id", userId);
        LiveKitProperties properties = new LiveKitProperties();
        properties.setUrl("ws://localhost:7880");
        properties.setApiKey("devkey");
        properties.setApiSecret("secret");
        service = new LiveKitServiceImpl(rooms, properties);
    }

    @Test
    void createsJwtForRoomMember() {
        when(rooms.findByIdAndMembers_Id(roomId, userId))
                .thenReturn(Optional.of(new ChatRoom("Room", user)));

        assertFalse(service.createToken(user, roomId).token().isBlank());
    }

    @Test
    void rejectsUserWhoIsNotRoomMember() {
        when(rooms.findByIdAndMembers_Id(roomId, userId)).thenReturn(Optional.empty());

        assertThrows(BusinessException.class, () -> service.createToken(user, roomId));
    }
}
