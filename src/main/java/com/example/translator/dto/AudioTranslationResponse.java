package com.example.translator.dto;

public record AudioTranslationResponse(
        String sourceLanguage,
        String targetLanguage,
        String transcript,
        String translatedText,
        boolean empty,
        String translationError) {
    public AudioTranslationResponse(String sourceLanguage, String targetLanguage,
                                    String transcript, String translatedText, boolean empty) {
        this(sourceLanguage, targetLanguage, transcript, translatedText, empty, null);
    }
}
