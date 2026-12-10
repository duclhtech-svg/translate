package com.example.translator.service.impl;

import com.example.translator.service.TranslationEngine;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;

@Component
public class MockTranslationEngine implements TranslationEngine {
    @Override
    public byte[] translate(byte[] source, String filename, String sourceLanguage, String targetLanguage) {
        if (filename.toLowerCase().endsWith(".txt")) {
            String text = new String(source, StandardCharsets.UTF_8);
            return ("[MOCK TRANSLATION " + sourceLanguage + " -> " + targetLanguage + "]\n" + text)
                    .getBytes(StandardCharsets.UTF_8);
        }
        // Keep binary Office/PDF containers readable; replace this mock with a format-aware provider.
        return source;
    }
}
