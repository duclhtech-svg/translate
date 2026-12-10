package com.example.translator.service.impl;

import com.example.translator.config.LiveKitProperties;
import com.example.translator.dto.LiveKitTokenResponse;
import com.example.translator.entity.AppUser;
import com.example.translator.exception.BusinessException;
import com.example.translator.repository.ChatRoomRepository;
import com.example.translator.service.LiveKitService;
import io.livekit.server.AccessToken;
import io.livekit.server.CanPublish;
import io.livekit.server.CanPublishData;
import io.livekit.server.CanSubscribe;
import io.livekit.server.RoomJoin;
import io.livekit.server.RoomName;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class LiveKitServiceImpl implements LiveKitService {
    private final ChatRoomRepository rooms;
    private final LiveKitProperties properties;

    public LiveKitServiceImpl(ChatRoomRepository rooms, LiveKitProperties properties) {
        this.rooms = rooms;
        this.properties = properties;
    }

    @Override
    public LiveKitTokenResponse createToken(AppUser user, UUID roomId) {
        if (rooms.findByIdAndMembers_Id(roomId, user.getId()).isEmpty()) {
            throw new BusinessException("Join the room before starting a video call");
        }
        AccessToken token = new AccessToken(properties.getApiKey(), properties.getApiSecret());
        token.setName(user.getDisplayName());
        token.setIdentity(user.getId().toString());
        token.addGrants(new RoomJoin(true), new RoomName(roomId.toString()), new CanPublish(true),
                new CanSubscribe(true), new CanPublishData(true));
        try {
            return new LiveKitTokenResponse(properties.getUrl(), token.toJwt());
        } catch (Exception exception) {
            throw new BusinessException("Could not create LiveKit access token", exception);
        }
    }
}
