package com.example.translator.service.impl;

import com.example.translator.service.ChatTranslationEngine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "app.translation", name = "provider", havingValue = "mock", matchIfMissing = true)
public class MockChatTranslationEngine implements ChatTranslationEngine {
    @Override
    public String translate(String content, String sourceLanguage, String targetLanguage) {
        return content;
    }
}
