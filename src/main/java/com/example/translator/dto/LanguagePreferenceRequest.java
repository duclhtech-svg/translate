package com.example.translator.dto;

import jakarta.validation.constraints.NotBlank;

public record LanguagePreferenceRequest(@NotBlank String language) {}
