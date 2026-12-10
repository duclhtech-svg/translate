package com.example.translator.controller.api;

import com.example.translator.dto.LiveKitTokenResponse;
import com.example.translator.service.LiveKitService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.UUID;

@RestController
@RequestMapping("/api/livekit")
public class LiveKitTokenController {
    private final LiveKitService liveKit;
    private final CurrentUserResolver currentUser;
    public LiveKitTokenController(LiveKitService liveKit, CurrentUserResolver currentUser) {
        this.liveKit = liveKit;
        this.currentUser = currentUser;
    }

    @PostMapping("/token")
    public LiveKitTokenResponse token(Authentication authentication, @RequestParam UUID roomId) {
        return liveKit.createToken(currentUser.get(authentication), roomId);
    }
}
