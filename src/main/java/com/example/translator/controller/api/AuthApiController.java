package com.example.translator.controller.api;

import com.example.translator.dto.RegisterRequest;
import com.example.translator.service.UserAccountService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthApiController {
    private final UserAccountService accounts;
    public AuthApiController(UserAccountService accounts) { this.accounts = accounts; }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, String> register(@Valid @RequestBody RegisterRequest request) {
        var user = accounts.register(request);
        return Map.of("id", user.getId().toString(), "email", user.getEmail(), "displayName", user.getDisplayName());
    }
}
