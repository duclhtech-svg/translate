package com.example.translator.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ChatMessageRequest(@NotBlank @Size(max = 4000) String content,
                                 @Pattern(regexp = "(?i:auto|[a-z]{2,3}([_-][a-z]{2,4})?)") String sourceLanguage,
                                 @Pattern(regexp = "(?i)[a-z]{2,3}([_-][a-z]{2,4})?") String targetLanguage,
                                 boolean translateForRecipients) {}
