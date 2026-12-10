package com.example.translator.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 190) String email,
        @NotBlank @Size(min = 2, max = 80) String displayName,
        @NotBlank @Size(min = 10, max = 72) String password) {}
