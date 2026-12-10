package com.example.translator.service;

import com.example.translator.dto.TextTranslationRequest;
import com.example.translator.dto.TextTranslationResponse;

public interface TextTranslationService {
    TextTranslationResponse translate(TextTranslationRequest request);
}
