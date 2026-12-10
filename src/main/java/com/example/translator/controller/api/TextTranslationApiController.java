package com.example.translator.controller.api;

import com.example.translator.dto.TextTranslationRequest;
import com.example.translator.dto.TextTranslationResponse;
import com.example.translator.service.TextTranslationService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/text-translations")
public class TextTranslationApiController {
    private final TextTranslationService translations;

    public TextTranslationApiController(TextTranslationService translations) {
        this.translations = translations;
    }

    @PostMapping
    public TextTranslationResponse translate(@Valid @RequestBody TextTranslationRequest request) {
        return translations.translate(request);
    }
}
