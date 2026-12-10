package com.example.translator.service;

import com.example.translator.dto.RegisterRequest;
import com.example.translator.entity.AppUser;
import org.springframework.security.core.userdetails.UserDetailsService;

public interface UserAccountService extends UserDetailsService {
    AppUser register(RegisterRequest request);
    AppUser updatePreferredLanguage(String email, String language);
}
