package com.example.translator.controller.api;

import com.example.translator.dto.LanguagePreferenceRequest;
import com.example.translator.service.UserAccountService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/users/me")
public class UserPreferenceController {
    private final UserAccountService accounts;
    public UserPreferenceController(UserAccountService accounts) { this.accounts = accounts; }

    @PostMapping("/language")
    public Map<String, String> updateLanguage(Authentication authentication,
                                              @Valid @RequestBody LanguagePreferenceRequest request) {
        var user = accounts.updatePreferredLanguage(authentication.getName(), request.language());
        return Map.of("preferredLanguage", user.getPreferredLanguage());
    }
}
