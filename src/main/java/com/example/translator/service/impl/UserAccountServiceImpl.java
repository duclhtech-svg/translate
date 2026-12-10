package com.example.translator.service.impl;

import com.example.translator.dto.RegisterRequest;
import com.example.translator.entity.AppUser;
import com.example.translator.exception.BusinessException;
import com.example.translator.repository.UserRepository;
import com.example.translator.service.UserAccountService;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAccountServiceImpl implements UserAccountService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;

    public UserAccountServiceImpl(UserRepository users, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public AppUser register(RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email)) throw new BusinessException("An account with this email already exists");
        return users.save(new AppUser(email, request.displayName(), passwordEncoder.encode(request.password())));
    }

    @Override
    @Transactional
    public AppUser updatePreferredLanguage(String email, String language) {
        if (language == null || !language.matches("[a-zA-Z]{2,3}([_-][a-zA-Z]{2,4})?")) {
            throw new BusinessException("Language must be a valid language code");
        }
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        user.setPreferredLanguage(language.replace('_', '-').toLowerCase(java.util.Locale.ROOT));
        return user;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        AppUser appUser = users.findByEmailIgnoreCase(username)
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        return User.withUsername(appUser.getEmail()).password(appUser.getPasswordHash()).roles("USER").build();
    }
}
