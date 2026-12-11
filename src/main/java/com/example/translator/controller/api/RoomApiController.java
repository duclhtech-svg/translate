package com.example.translator.controller.api;

import com.example.translator.dto.ChatMessagePayload;
import com.example.translator.dto.CreateRoomRequest;
import com.example.translator.dto.RoomResponse;
import com.example.translator.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/rooms")
public class RoomApiController {
    private final ChatService chat;
    private final CurrentUserResolver currentUser;

    public RoomApiController(ChatService chat, CurrentUserResolver currentUser) {
        this.chat = chat;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<RoomResponse> list(Authentication authentication) {
        return chat.listRooms(currentUser.get(authentication)).stream().map(RoomResponse::from).toList();
    }

    @GetMapping("/discover")
    public List<RoomResponse> discover() {
        return chat.discoverRooms().stream().filter(room -> room.getMembers().size() < 2)
                .map(RoomResponse::from).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomResponse create(Authentication authentication, @Valid @RequestBody CreateRoomRequest request) {
        return RoomResponse.from(chat.createRoom(request.name(), currentUser.get(authentication),
                request.languageA(), request.languageB()));
    }

    @PostMapping("/{roomId}/join")
    public RoomResponse join(Authentication authentication, @PathVariable UUID roomId) {
        return RoomResponse.from(chat.joinRoom(roomId, currentUser.get(authentication)));
    }

    @PostMapping("/{roomId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(Authentication authentication, @PathVariable UUID roomId) {
        chat.leaveRoom(roomId, currentUser.get(authentication));
    }

    @GetMapping("/{roomId}/messages")
    public List<ChatMessagePayload> messages(Authentication authentication, @PathVariable UUID roomId) {
        return chat.recentMessages(roomId, currentUser.get(authentication));
    }
}
