package com.example.translator.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record AudioCaptionChatRequest(
        @NotNull UUID roomId,
        @NotBlank @Size(max = 4000) String transcript,
        String sourceLanguage) {
}
