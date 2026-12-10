package com.example.translator.controller.api;

import com.example.translator.entity.AppUser;
import com.example.translator.exception.ResourceNotFoundException;
import com.example.translator.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class CurrentUserResolver {
    private final UserRepository users;
    public CurrentUserResolver(UserRepository users) { this.users = users; }
    public AppUser get(Authentication authentication) {
        return get(authentication.getName());
    }
    public AppUser get(String email) {
        return users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));
    }
}
