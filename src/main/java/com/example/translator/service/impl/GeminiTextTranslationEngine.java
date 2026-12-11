package com.example.translator.service.impl;

import com.example.translator.config.TranslationProperties;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.ChatTranslationEngine;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "app.translation", name = "provider", havingValue = "gemini")
public class GeminiTextTranslationEngine implements ChatTranslationEngine {
    private static final String SYSTEM_PROMPT = "You are a precise real-time translator. "
            + "Translate the user's text faithfully and naturally into the requested target language. "
            + "Output ONLY the translated text with no explanations, quotes, or extra commentary.";
    private static final String AI_STUDIO_HOST = "generativelanguage.googleapis.com";
    private static final String VERTEX_PUBLISHERS_BASE = "https://aiplatform.googleapis.com/v1/publishers/google/models/";

    private final RestClient restClient;
    private final String url;
    private final String apiKey;
    private final String model;

    @Autowired
    public GeminiTextTranslationEngine(TranslationProperties properties, RestClient.Builder builder) {
        this(properties, builder, true);
    }

    GeminiTextTranslationEngine(TranslationProperties properties, RestClient.Builder builder, boolean configureTimeouts) {
        TranslationProperties.Gemini gemini = properties.getGemini();
        if (configureTimeouts) {
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(gemini.getConnectTimeoutMs()))
                    .build();
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(Duration.ofMillis(gemini.getReadTimeoutMs()));
            builder.requestFactory(requestFactory);
        }
        this.restClient = builder.build();
        this.url = gemini.getUrl() == null ? "" : gemini.getUrl().trim().replaceAll("/+$", "");
        this.apiKey = gemini.getApiKey() == null ? "" : gemini.getApiKey().trim();
        this.model = gemini.getModel() == null ? "" : gemini.getModel().trim();
    }

    @Override
    public String translate(String content, String sourceLanguage, String targetLanguage) {
        if (apiKey.isBlank()) {
            throw new BusinessException("Gemini API key is not configured");
        }
        String sourceLabel = describeLanguage(sourceLanguage, true);
        String targetLabel = describeLanguage(targetLanguage, false);
        String userPrompt = "Translate from " + sourceLabel + " to " + targetLabel + ":\n" + content;

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", 0.1);
        if (model.startsWith("gemini-2.5")) {
            generationConfig.put("thinkingConfig", Map.of("thinkingBudget", 0));
        }

        Map<String, Object> request = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", SYSTEM_PROMPT))),
                "contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", userPrompt)))),
                "generationConfig", generationConfig
        );

        try {
            Map<?, ?> response = restClient.post()
                    .uri(resolveEndpoint(url, model, apiKey))
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", apiKey)
                    .body(request)
                    .retrieve()
                    .body(Map.class);
            String translated = extractText(response);
            if (!translated.isBlank()) return translated;
            throw new BusinessException("Gemini returned an empty translation");
        } catch (RestClientException exception) {
            throw new BusinessException("Gemini translation request failed: " + exception.getMessage(), exception);
        }
    }

    static String resolveEndpoint(String configuredUrl, String model, String apiKey) {
        String baseUrl = configuredUrl == null ? "" : configuredUrl.trim().replaceAll("/+$", "");
        if (apiKey != null && apiKey.startsWith("AQ.") && baseUrl.contains(AI_STUDIO_HOST)) {
            return VERTEX_PUBLISHERS_BASE + model + ":generateContent";
        }
        if (baseUrl.contains("aiplatform.googleapis.com")) {
            return baseUrl + "/v1/publishers/google/models/" + model + ":generateContent";
        }
        return baseUrl + "/v1beta/models/" + model + ":generateContent";
    }

    private static String extractText(Map<?, ?> response) {
        if (response == null || !(response.get("candidates") instanceof List<?> candidates) || candidates.isEmpty()) {
            return "";
        }
        Object first = candidates.get(0);
        if (!(first instanceof Map<?, ?> candidate) || !(candidate.get("content") instanceof Map<?, ?> content)) {
            return "";
        }
        if (!(content.get("parts") instanceof List<?> parts) || parts.isEmpty()) {
            return "";
        }
        StringBuilder combined = new StringBuilder();
        for (Object item : parts) {
            if (!(item instanceof Map<?, ?> part) || Boolean.TRUE.equals(part.get("thought"))) {
                continue;
            }
            if (part.get("text") instanceof String text && !text.isBlank()) {
                if (!combined.isEmpty()) combined.append('\n');
                combined.append(text.trim());
            }
        }
        return combined.toString().trim();
    }

    private static String describeLanguage(String language, boolean allowAuto) {
        if (language == null || language.isBlank()) {
            if (allowAuto) return "auto-detected language";
            throw new BusinessException("Target language must be provided for Gemini");
        }
        String normalized = language.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        if ("auto".equals(normalized)) {
            if (allowAuto) return "auto-detected language";
            throw new BusinessException("Target language cannot be auto for Gemini");
        }
        String base = normalized.split("-", 2)[0];
        return switch (base) {
            case "en" -> "English (en)";
            case "vi" -> "Vietnamese (vi)";
            case "ja" -> "Japanese (ja)";
            case "ko" -> "Korean (ko)";
            case "zh" -> "Chinese (zh)";
            case "fr" -> "French (fr)";
            case "de" -> "German (de)";
            case "es" -> "Spanish (es)";
            default -> normalized;
        };
    }
}
