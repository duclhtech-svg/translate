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
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws").setAllowedOriginPatterns(allowedOrigins).withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor != null && StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
                    String destination = accessor.getDestination();
                    if (destination != null && destination.startsWith("/topic/rooms/")) {
                        if (accessor.getUser() == null) throw new IllegalArgumentException("Authentication required");
                        try {
                            UUID roomId = UUID.fromString(destination.substring("/topic/rooms/".length()));
                            UUID userId = users.findByEmailIgnoreCase(accessor.getUser().getName())
                                    .orElseThrow(() -> new IllegalArgumentException("Unknown user")).getId();
                            if (rooms.findByIdAndMembers_Id(roomId, userId).isEmpty()) {
                                throw new IllegalArgumentException("Room membership required");
                            }
                        } catch (IllegalArgumentException exception) {
                            throw exception;
                        }
                    }
                }
                return message;
            }
        });
    }
}
