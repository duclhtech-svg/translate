package com.example.translator.service;

public interface TextTranslationEngine {
    String translate(String text, String sourceLanguage, String targetLanguage);
}
