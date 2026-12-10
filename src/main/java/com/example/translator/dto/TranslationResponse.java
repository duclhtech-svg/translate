package com.example.translator.dto;

import com.example.translator.entity.TranslationJob;
import com.example.translator.entity.TranslationStatus;
import java.time.Instant;
import java.util.UUID;

public record TranslationResponse(UUID id, String filename, String sourceLanguage, String targetLanguage,
                                  TranslationStatus status, String failureReason, Instant createdAt,
                                  Instant updatedAt, String downloadUrl) {
    public static TranslationResponse from(TranslationJob job, String downloadUrl) {
        return new TranslationResponse(job.getId(), job.getOriginalFilename(), job.getSourceLanguage(),
                job.getTargetLanguage(), job.getStatus(), job.getFailureReason(), job.getCreatedAt(),
                job.getUpdatedAt(), downloadUrl);
    }
}
