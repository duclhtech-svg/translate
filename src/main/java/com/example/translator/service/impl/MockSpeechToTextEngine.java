package com.example.translator.service.impl;

import com.example.translator.dto.SpeechTranscription;
import com.example.translator.service.SpeechToTextEngine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.util.Locale;

@Component
@ConditionalOnProperty(prefix = "app.speech", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockSpeechToTextEngine implements SpeechToTextEngine {
    @Override
    public SpeechTranscription transcribe(byte[] audioBytes, String filename, String contentType, String sourceLanguage) {
        String normalizedLanguage = normalizeOrDefault(sourceLanguage);
        if (audioBytes == null || audioBytes.length == 0) {
            return new SpeechTranscription("", normalizedLanguage);
        }
        String detectedLanguage = "auto".equals(normalizedLanguage) ? "en" : normalizedLanguage;
        return new SpeechTranscription("[Mock system audio transcript]", detectedLanguage);
    }

    private String normalizeOrDefault(String sourceLanguage) {
        if (sourceLanguage == null || sourceLanguage.isBlank()) return "auto";
        return sourceLanguage.trim().replace('_', '-').toLowerCase(Locale.ROOT);
    }
}
