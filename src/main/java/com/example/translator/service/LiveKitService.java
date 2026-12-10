package com.example.translator.service;

import com.example.translator.dto.LiveKitTokenResponse;
import com.example.translator.entity.AppUser;
import java.util.UUID;

public interface LiveKitService {
    LiveKitTokenResponse createToken(AppUser user, UUID roomId);
}
