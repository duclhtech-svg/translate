package com.example.translator.config;

import com.example.translator.entity.AppUser;
import com.example.translator.entity.ChatRoom;
import com.example.translator.repository.ChatRoomRepository;
import com.example.translator.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WebSocketConfigTest {
    private final UUID roomId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final String email = "member@example.test";
    private ChatRoomRepository rooms;
    private UserRepository users;
    private ChannelInterceptor interceptor;

    @BeforeEach
    void setUp() {
        rooms = mock(ChatRoomRepository.class);
        users = mock(UserRepository.class);
        AppUser user = new AppUser(email, "Member", "hash");
        ReflectionTestUtils.setField(user, "id", userId);
        when(users.findByEmailIgnoreCase(email)).thenReturn(Optional.of(user));
        interceptor = new WebSocketConfig(rooms, users, new String[0]).roomMembershipInterceptor();
    }

    @Test
    void allowsRoomMemberToSubscribeAndSend() {
        AppUser member = new AppUser(email, "Member", "hash");
        when(rooms.findByIdAndMembers_Id(roomId, userId)).thenReturn(Optional.of(new ChatRoom("Room", member)));

        assertDoesNotThrow(() -> intercept(StompCommand.SUBSCRIBE, "/topic/rooms/" + roomId));
        assertDoesNotThrow(() -> intercept(StompCommand.SEND, "/app/rooms/" + roomId + "/send"));
        verify(rooms, times(2)).findByIdAndMembers_Id(roomId, userId);
    }

    @Test
    void rejectsNonMemberSubscribeAndSend() {
        when(rooms.findByIdAndMembers_Id(roomId, userId)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class,
                () -> intercept(StompCommand.SUBSCRIBE, "/topic/rooms/" + roomId));
        assertThrows(IllegalArgumentException.class,
                () -> intercept(StompCommand.SEND, "/app/rooms/" + roomId + "/send"));
    }

    private Message<?> intercept(StompCommand command, String destination) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setDestination(destination);
        accessor.setUser(() -> email);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
        return interceptor.preSend(message, mock(MessageChannel.class));
    }
}
