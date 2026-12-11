package com.example.translator.service.impl;

import com.example.translator.config.TranslationProperties;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.ChatTranslationEngine;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "app.translation", name = "provider", havingValue = "libretranslate")
public class LibreTranslateTextEngine implements ChatTranslationEngine {
    private final RestClient restClient;
    private final String url;
    private final String apiKey;

    @Autowired
    public LibreTranslateTextEngine(TranslationProperties properties, RestClient.Builder builder) {
        this(properties, builder, true);
    }

    LibreTranslateTextEngine(TranslationProperties properties, RestClient.Builder builder, boolean configureTimeouts) {
        TranslationProperties.LibreTranslate libre = properties.getLibretranslate();
        if (configureTimeouts) {
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(libre.getConnectTimeoutMs()))
                    .build();
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(Duration.ofMillis(libre.getReadTimeoutMs()));
            builder.requestFactory(requestFactory);
        }
        this.restClient = builder.build();
        this.url = libre.getUrl().replaceAll("/+$", "");
        this.apiKey = libre.getApiKey();
    }

    @Override
    public String translate(String content, String sourceLanguage, String targetLanguage) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("q", content);
        request.put("source", normalizeLanguage(sourceLanguage));
        request.put("target", normalizeLanguage(targetLanguage));
        request.put("format", "text");
        if (apiKey != null && !apiKey.isBlank()) request.put("api_key", apiKey);

        try {
            Map<?, ?> response = restClient.post().uri(url + "/translate")
                    .body(request).retrieve().body(Map.class);
            Object translatedText = response == null ? null : response.get("translatedText");
            if (translatedText instanceof String translated && !translated.isBlank()) return translated;
            throw new BusinessException("LibreTranslate returned an empty translation");
        } catch (RestClientException exception) {
            throw new BusinessException("LibreTranslate request failed: " + exception.getMessage(), exception);
        }
    }

    static String normalizeLanguage(String language) {
        if (language == null || language.isBlank()) {
            throw new BusinessException("Language must be provided for LibreTranslate");
        }
        String normalized = language.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        if ("auto".equals(normalized)) return normalized;
        if ("zh-cn".equals(normalized) || "zh-tw".equals(normalized)) return "zh";
        String base = normalized.split("-", 2)[0];
        if (!base.matches("[a-z]{2,3}")) {
            throw new BusinessException("Unsupported language code for LibreTranslate: " + language);
        }
        return base;
    }
}
