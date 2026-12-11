package com.example.translator.service.impl;

import com.example.translator.config.TranslationProperties;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.ChatTranslationEngine;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

@Component
@ConditionalOnProperty(prefix = "app.translation", name = "provider", havingValue = "google-web")
public class GoogleWebTranslationEngine implements ChatTranslationEngine {
    private final RestClient restClient;
    private final String url;

    @Autowired
    public GoogleWebTranslationEngine(TranslationProperties properties, RestClient.Builder builder) {
        this(properties, builder, true);
    }

    GoogleWebTranslationEngine(TranslationProperties properties, RestClient.Builder builder, boolean configureTimeouts) {
        TranslationProperties.GoogleWeb googleWeb = properties.getGoogleWeb();
        if (configureTimeouts) {
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(googleWeb.getConnectTimeoutMs()))
                    .build();
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(Duration.ofMillis(googleWeb.getReadTimeoutMs()));
            builder.requestFactory(requestFactory);
        }
        this.restClient = builder.build();
        this.url = googleWeb.getUrl() == null ? "" : googleWeb.getUrl().trim().replaceAll("/+$", "");
    }

    @Override
    public String translate(String content, String sourceLanguage, String targetLanguage) {
        String source = normalizeLanguage(sourceLanguage, true);
        String target = normalizeLanguage(targetLanguage, false);
        URI uri = UriComponentsBuilder.fromUriString(url + "/translate_a/single")
                .queryParam("client", "gtx")
                .queryParam("sl", source)
                .queryParam("tl", target)
                .queryParam("dt", "t")
                .queryParam("q", "{q}")
                .encode(StandardCharsets.UTF_8)
                .buildAndExpand(content)
                .toUri();

        try {
            List<?> response = restClient.get().uri(uri).retrieve().body(List.class);
            String translated = extractText(response);
            if (!translated.isBlank()) return translated;
            throw new BusinessException("Google Translate returned an empty translation");
        } catch (RestClientException exception) {
            throw new BusinessException("Google Translate request failed: " + exception.getMessage(), exception);
        }
    }

    private static String extractText(List<?> response) {
        if (response == null || response.isEmpty() || !(response.get(0) instanceof List<?> segments)) {
            return "";
        }
        StringBuilder combined = new StringBuilder();
        for (Object segment : segments) {
            if (segment instanceof List<?> parts && !parts.isEmpty() && parts.get(0) instanceof String part) {
                combined.append(part);
            }
        }
        return combined.toString().trim();
    }

    static String normalizeLanguage(String language, boolean allowAuto) {
        if (language == null || language.isBlank()) {
            if (allowAuto) return "auto";
            throw new BusinessException("Target language must be provided for Google Translate");
        }
        String normalized = language.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        if ("auto".equals(normalized)) {
            if (allowAuto) return "auto";
            throw new BusinessException("Target language cannot be auto for Google Translate");
        }
        if ("zh".equals(normalized) || "zh-cn".equals(normalized)) return "zh-CN";
        if ("zh-tw".equals(normalized)) return "zh-TW";
        String base = normalized.split("-", 2)[0];
        if (!base.matches("[a-z]{2,3}")) {
            throw new BusinessException("Unsupported language code for Google Translate: " + language);
        }
        return base;
    }
}
