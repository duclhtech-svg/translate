package com.example.translator.service.impl;

import com.example.translator.dto.TextTranslationRequest;
import com.example.translator.dto.TextTranslationResponse;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.TextTranslationEngine;
import com.example.translator.service.TextTranslationService;
import org.springframework.stereotype.Service;
import java.util.Locale;

@Service
public class TextTranslationServiceImpl implements TextTranslationService {
    private final TextTranslationEngine engine;

    public TextTranslationServiceImpl(TextTranslationEngine engine) {
        this.engine = engine;
    }

    @Override
    public TextTranslationResponse translate(TextTranslationRequest request) {
        String source = normalize(request.sourceLanguage());
        String target = normalize(request.targetLanguage());
        if (source.equals(target)) throw new BusinessException("Source and target languages must be different");
        return new TextTranslationResponse(source, target, engine.translate(request.text(), source, target));
    }

    private String normalize(String language) {
        if (language == null || !language.matches("(?i:auto|[a-z]{2,3}([_-][a-z]{2,4})?)")) {
            throw new BusinessException("Language must be a valid language code");
        }
        return language.replace('_', '-').toLowerCase(Locale.ROOT);
    }
}
