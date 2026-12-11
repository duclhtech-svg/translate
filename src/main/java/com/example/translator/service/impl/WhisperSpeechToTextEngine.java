package com.example.translator.service.impl;

import com.example.translator.config.SpeechProperties;
import com.example.translator.dto.SpeechTranscription;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.SpeechToTextEngine;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(prefix = "app.speech", name = "provider", havingValue = "whisper")
public class WhisperSpeechToTextEngine implements SpeechToTextEngine {
    private final RestClient restClient;
    private final String url;
    private final String model;
    private final String apiKey;

    @Autowired
    public WhisperSpeechToTextEngine(SpeechProperties properties, RestClient.Builder builder) {
        this(properties, builder, true);
    }

    WhisperSpeechToTextEngine(SpeechProperties properties, RestClient.Builder builder, boolean configureTimeouts) {
        SpeechProperties.Whisper whisper = properties.getWhisper();
        if (configureTimeouts) {
            HttpClient httpClient = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(whisper.getConnectTimeoutMs()))
                    .build();
            JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
            requestFactory.setReadTimeout(Duration.ofMillis(whisper.getReadTimeoutMs()));
            builder.requestFactory(requestFactory);
        }
        this.restClient = builder.build();
        this.url = whisper.getUrl().replaceAll("/+$", "");
        this.model = whisper.getModel();
        this.apiKey = whisper.getApiKey();
    }

    @Override
    public SpeechTranscription transcribe(byte[] audioBytes, String filename, String contentType, String sourceLanguage) {
        if (audioBytes == null || audioBytes.length == 0) {
            throw new BusinessException("Audio chunk is empty");
        }
        String normalizedSource = normalizeLanguage(sourceLanguage);
        String safeName = (filename == null || filename.isBlank()) ? "chunk.webm" : filename.trim();

        HttpHeaders fileHeaders = new HttpHeaders();
        fileHeaders.setContentType(resolveMediaType(contentType));
        ByteArrayResource resource = new ByteArrayResource(audioBytes) {
            @Override
            public String getFilename() {
                return safeName;
            }
        };

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("file", new HttpEntity<>(resource, fileHeaders));
        body.add("model", model);
        body.add("response_format", "verbose_json");
        body.add("temperature", "0");
        if (!"auto".equals(normalizedSource)) {
            body.add("language", normalizedSource);
        }

        try {
            RestClient.RequestBodySpec spec = restClient.post()
                    .uri(url + "/v1/audio/transcriptions")
                    .contentType(MediaType.MULTIPART_FORM_DATA);
            if (apiKey != null && !apiKey.isBlank()) {
                spec.header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey);
            }
            Map<?, ?> response = spec.body(body).retrieve().body(Map.class);
            String text = response != null && response.get("text") instanceof String rawText ? rawText.trim() : "";
            String rawLanguage = response != null && response.get("language") instanceof String lang ? lang : null;
            String detectedLanguage = normalizeDetectedLanguage(rawLanguage, normalizedSource);
            return new SpeechTranscription(text, detectedLanguage);
        } catch (RestClientException exception) {
            throw new BusinessException("Speech-to-text request failed: " + exception.getMessage(), exception);
        }
    }

    private static String normalizeDetectedLanguage(String rawLanguage, String fallbackSource) {
        if (rawLanguage == null || rawLanguage.isBlank()) {
            return fallbackSource;
        }
        try {
            return normalizeLanguage(rawLanguage);
        } catch (BusinessException exception) {
            return fallbackSource;
        }
    }

    static String normalizeLanguage(String language) {
        if (language == null || language.isBlank()) {
            return "auto";
        }
        String normalized = language.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        if ("auto".equals(normalized)) return "auto";
        String mappedName = switch (normalized) {
            case "english" -> "en";
            case "vietnamese" -> "vi";
            case "japanese" -> "ja";
            case "korean" -> "ko";
            case "chinese", "mandarin" -> "zh";
            case "french" -> "fr";
            case "german" -> "de";
            case "spanish" -> "es";
            default -> null;
        };
        if (mappedName != null) return mappedName;
        if ("zh-cn".equals(normalized) || "zh-tw".equals(normalized)) return "zh";
        String base = normalized.split("-", 2)[0];
        if (!base.matches("[a-z]{2,3}")) {
            throw new BusinessException("Unsupported language code for Whisper: " + language);
        }
        return base;
    }

    private static MediaType resolveMediaType(String contentType) {
        if (contentType == null || contentType.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(contentType);
        } catch (InvalidMediaTypeException exception) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }
}
