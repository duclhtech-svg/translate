package com.example.translator.service.impl;

import com.example.translator.config.GoogleAppsScriptProperties;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.ChatTranslationEngine;
import com.example.translator.service.TextTranslationEngine;
import com.example.translator.service.TranslationEngine;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Component
public class GoogleAppsScriptTranslationEngine
        implements TranslationEngine, TextTranslationEngine, ChatTranslationEngine {
    private static final int MAX_REQUEST_LENGTH = 20_000;
    private static final Set<String> SUPPORTED_LANGUAGES =
            Set.of("en", "vi", "ja", "ko", "zh", "fr", "de", "es");

    private final GoogleAppsScriptProperties properties;
    private final RestClient restClient;

    @Autowired
    public GoogleAppsScriptTranslationEngine(GoogleAppsScriptProperties properties) {
        this(properties, createRestClient());
    }

    GoogleAppsScriptTranslationEngine(GoogleAppsScriptProperties properties, RestClient restClient) {
        this.properties = properties;
        this.restClient = restClient;
    }

    private static RestClient createRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(60));
        return RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public String translate(String text, String sourceLanguage, String targetLanguage) {
        requireConfiguration();
        requireSupportedLanguage(sourceLanguage, true);
        requireSupportedLanguage(targetLanguage, false);

        StringBuilder translated = new StringBuilder(text.length());
        for (String chunk : splitText(text, MAX_REQUEST_LENGTH)) {
            translated.append(translateChunk(chunk, sourceLanguage, targetLanguage));
        }
        return translated.toString();
    }

    @Override
    public byte[] translate(byte[] source, String filename, String sourceLanguage, String targetLanguage) {
        if (filename == null || !filename.toLowerCase(Locale.ROOT).endsWith(".txt")) {
            throw new BusinessException("Google Apps Script document translation currently supports .txt files only");
        }
        String text = new String(source, StandardCharsets.UTF_8);
        return translate(text, sourceLanguage, targetLanguage).getBytes(StandardCharsets.UTF_8);
    }

    private String translateChunk(String text, String sourceLanguage, String targetLanguage) {
        String from = "auto".equalsIgnoreCase(sourceLanguage) ? "" : sourceLanguage;
        TranslationRequest request = new TranslationRequest(
                properties.getToken(), text, from, targetLanguage);
        try {
            TranslationResponse response = restClient.post()
                    .uri(URI.create(properties.getUrl()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(TranslationResponse.class);
            if (response == null) {
                throw new BusinessException("Google Apps Script returned an empty response");
            }
            if (response.error() != null && !response.error().isBlank()) {
                throw new BusinessException("Google Apps Script rejected the translation request: " + response.error());
            }
            if (response.translatedText() == null) {
                throw new BusinessException("Google Apps Script response did not contain translatedText");
            }
            return response.translatedText();
        } catch (RestClientException | IllegalArgumentException exception) {
            throw new BusinessException("Could not call the Google Apps Script translation service", exception);
        }
    }

    private void requireConfiguration() {
        if (properties.getUrl() == null || properties.getUrl().isBlank()
                || properties.getToken() == null || properties.getToken().isBlank()) {
            throw new BusinessException("Google Apps Script URL and token must be configured");
        }
    }

    private void requireSupportedLanguage(String language, boolean allowAuto) {
        if (language == null) {
            throw new BusinessException("A language must be selected for Google Apps Script translation");
        }
        String normalized = language.toLowerCase(Locale.ROOT);
        if ((allowAuto && "auto".equals(normalized)) || SUPPORTED_LANGUAGES.contains(normalized)) {
            return;
        }
        throw new BusinessException("Google Apps Script does not support language: " + language);
    }

    private List<String> splitText(String text, int maxLength) {
        var chunks = new java.util.ArrayList<String>();
        String remaining = text;
        while (remaining.length() > maxLength) {
            int splitAt = remaining.lastIndexOf('\n', maxLength);
            if (splitAt < maxLength / 2) {
                splitAt = remaining.lastIndexOf(' ', maxLength);
            }
            if (splitAt < maxLength / 2) {
                splitAt = maxLength;
                if (Character.isHighSurrogate(remaining.charAt(splitAt - 1))
                        && Character.isLowSurrogate(remaining.charAt(splitAt))) {
                    splitAt--;
                }
            }
            chunks.add(remaining.substring(0, splitAt));
            remaining = remaining.substring(splitAt);
        }
        chunks.add(remaining);
        return chunks;
    }

    private record TranslationRequest(String token, String text, String sourceLanguage, String targetLanguage) {}
    private record TranslationResponse(String translatedText, String error) {}
}
