package com.example.translator.config;

import com.example.translator.repository.ChatRoomRepository;
import com.example.translator.repository.UserRepository;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import java.util.UUID;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final ChatRoomRepository rooms;
    private final UserRepository users;
    private final String[] allowedOrigins;

    public WebSocketConfig(ChatRoomRepository rooms, UserRepository users,
                           @Value("${app.websocket.allowed-origins:http://localhost:*}") String[] allowedOrigins) {
        this.rooms = rooms;
        this.users = users;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic");
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns(allowedOrigins).withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(roomMembershipInterceptor());
    }

    ChannelInterceptor roomMembershipInterceptor() {
        return new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null) return message;
                String destination = accessor.getDestination();
                StompCommand command = accessor.getCommand();
                String roomIdValue = null;
                if (StompCommand.SUBSCRIBE.equals(command) && destination != null
                        && destination.startsWith("/topic/rooms/")) {
                    roomIdValue = destination.substring("/topic/rooms/".length());
                } else if (StompCommand.SEND.equals(command) && destination != null
                        && destination.startsWith("/app/rooms/") && destination.endsWith("/send")) {
                    roomIdValue = destination.substring("/app/rooms/".length(), destination.length() - "/send".length());
                }
                if (roomIdValue != null) {
                    if (accessor.getUser() == null) throw new IllegalArgumentException("Authentication required");
                    UUID roomId;
                    try {
                        roomId = UUID.fromString(roomIdValue);
                    } catch (IllegalArgumentException exception) {
                        throw new IllegalArgumentException("Invalid room id", exception);
                    }
                    UUID userId = users.findByEmailIgnoreCase(accessor.getUser().getName())
                            .orElseThrow(() -> new IllegalArgumentException("Unknown user")).getId();
                    if (rooms.findByIdAndMembers_Id(roomId, userId).isEmpty()) {
                        throw new IllegalArgumentException("Room membership required");
                    }
                }
                return message;
            }
        };
    }
}
