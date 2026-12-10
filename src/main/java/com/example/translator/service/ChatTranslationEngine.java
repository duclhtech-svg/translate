package com.example.translator.service;

public interface ChatTranslationEngine {
    String translate(String content, String sourceLanguage, String targetLanguage);
}
