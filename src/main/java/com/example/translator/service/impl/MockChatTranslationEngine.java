package com.example.translator.service.impl;

import com.example.translator.service.ChatTranslationEngine;
import org.springframework.stereotype.Component;

@Component
public class MockChatTranslationEngine implements ChatTranslationEngine {
    @Override
    public String translate(String content, String sourceLanguage, String targetLanguage) {
        return content;
    }
}
