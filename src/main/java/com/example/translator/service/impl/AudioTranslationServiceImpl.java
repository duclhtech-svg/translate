package com.example.translator.service.impl;

import com.example.translator.dto.AudioTranslationResponse;
import com.example.translator.dto.SpeechTranscription;
import com.example.translator.entity.AppUser;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.AudioTranslationService;
import com.example.translator.service.ChatService;
import com.example.translator.service.SpeechToTextEngine;
import com.example.translator.service.TextTranslationEngine;
import com.example.translator.util.FileParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

@Service
public class AudioTranslationServiceImpl implements AudioTranslationService {
    private static final Logger log = LoggerFactory.getLogger(AudioTranslationServiceImpl.class);
    static final long MAX_CHUNK_BYTES = 10L * 1024L * 1024L;
    private static final Set<String> ALLOWED_AUDIO_EXTENSIONS = Set.of("webm", "ogg", "wav", "mp3", "m4a", "mp4");
    private static final Pattern LANGUAGE_PATTERN = Pattern.compile("[a-zA-Z]{2,3}([_-][a-zA-Z]{2,4})?");
    private static final Set<String> WHISPER_HALLUCINATIONS = Set.of(
            "thank you",
            "thank you for watching",
            "thanks for watching",
            "subtitles by",
            "you",
            "ご視聴ありがとうございました",
            "チャンネル登録お願いします",
            "字幕"
    );

    private final SpeechToTextEngine speechToTextEngine;
    private final TextTranslationEngine textTranslationEngine;
    private final ChatService chatService;
    private final Executor translationExecutor;

    @Autowired
    public AudioTranslationServiceImpl(SpeechToTextEngine speechToTextEngine,
                                       TextTranslationEngine textTranslationEngine,
                                       ChatService chatService,
                                       @Qualifier("translationExecutor") Executor translationExecutor) {
        this.speechToTextEngine = speechToTextEngine;
        this.textTranslationEngine = textTranslationEngine;
        this.chatService = chatService;
        this.translationExecutor = translationExecutor;
    }

    AudioTranslationServiceImpl(SpeechToTextEngine speechToTextEngine,
                                TextTranslationEngine textTranslationEngine,
                                ChatService chatService) {
        this(speechToTextEngine, textTranslationEngine, chatService, Runnable::run);
    }

    @Override
    public AudioTranslationResponse transcribeAndTranslate(MultipartFile audio, String sourceLanguage,
                                                           String targetLanguage, UUID roomId, AppUser user,
                                                           boolean postToChat) {
        if (audio == null || audio.isEmpty()) {
            throw new BusinessException("A non-empty audio chunk is required");
        }
        if (audio.getSize() > MAX_CHUNK_BYTES) {
            throw new BusinessException("Audio chunk exceeds 10MB limit");
        }

        String filename = sanitizeFilename(audio.getOriginalFilename());
        String contentType = audio.getContentType();
        if (!isSupportedFormat(filename, contentType)) {
            throw new BusinessException("Unsupported audio format");
        }

        String source = normalizeSourceLanguage(sourceLanguage);
        String target = normalizeTargetLanguage(targetLanguage);
        if (postToChat && roomId == null) {
            throw new BusinessException("Room ID is required to post captions to chat");
        }
        if (roomId != null) {
            chatService.getMemberRoom(roomId, user);
        }

        byte[] bytes;
        try {
            bytes = audio.getBytes();
        } catch (IOException exception) {
            throw new BusinessException("Could not read uploaded audio chunk", exception);
        }

        SpeechTranscription transcription = speechToTextEngine.transcribe(bytes, filename, contentType, source);
        String transcript = transcription.text() == null ? "" : transcription.text().trim();
        String effectiveSource = resolveEffectiveSource(transcription.detectedLanguage(), source);

        if (transcript.isEmpty() || isLikelyHallucination(transcript)) {
            return new AudioTranslationResponse(effectiveSource, target, "", "", true);
        }

        TranslationAttempt attempt = translateSafely(transcript, effectiveSource, target);

        if (postToChat && roomId != null) {
            CompletableFuture.runAsync(() -> chatService.sendMessage(roomId, user, transcript, true, effectiveSource),
                    translationExecutor)
                    .exceptionally(exception -> {
                        log.warn("Could not post system audio caption to chat room {}", roomId, exception);
                        return null;
                    });
        }

        return new AudioTranslationResponse(
                effectiveSource, target, transcript, attempt.translatedText(), false, attempt.errorMessage());
    }

    @Override
    public void postCaptionToChat(UUID roomId, AppUser user, String transcript, String sourceLanguage) {
        if (roomId == null) {
            throw new BusinessException("Room ID is required to post captions to chat");
        }
        String normalizedTranscript = transcript == null ? "" : transcript.trim();
        if (normalizedTranscript.isEmpty()) {
            throw new BusinessException("Caption transcript is required");
        }
        String source = normalizeSourceLanguage(sourceLanguage);
        chatService.getMemberRoom(roomId, user);
        chatService.sendMessage(roomId, user, normalizedTranscript, true, source);
    }

    static boolean isLikelyHallucination(String transcript) {
        String stripped = transcript.replaceAll("[\\p{Punct}\\s…・、。！？]+", "").toLowerCase(Locale.ROOT);
        if (stripped.isEmpty()) {
            return true;
        }
        String normalizedPhrase = transcript.trim()
                .replaceAll("^[\\p{Punct}\\s…・、。！？]+|[\\p{Punct}\\s…・、。！？]+$", "")
                .toLowerCase(Locale.ROOT);
        return WHISPER_HALLUCINATIONS.contains(normalizedPhrase);
    }

    private TranslationAttempt translateSafely(String transcript, String effectiveSource, String target) {
        if (effectiveSource.equalsIgnoreCase(target)) {
            return new TranslationAttempt(transcript, null);
        }
        try {
            String translated = textTranslationEngine.translate(transcript, effectiveSource, target);
            return new TranslationAttempt(translated == null ? "" : translated, null);
        } catch (RuntimeException exception) {
            log.warn("Could not translate speech transcript from {} to {}", effectiveSource, target, exception);
            return new TranslationAttempt("", exception.getMessage());
        }
    }

    private record TranslationAttempt(String translatedText, String errorMessage) {
    }

    private String sanitizeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return "chunk.webm";
        }
        return FileParser.safeFilename(originalFilename);
    }

    private boolean isSupportedFormat(String filename, String contentType) {
        if (contentType != null) {
            String normalizedType = contentType.trim().toLowerCase(Locale.ROOT);
            if (normalizedType.startsWith("audio/") || normalizedType.equals("video/webm")
                    || normalizedType.startsWith("video/webm;")) {
                return true;
            }
        }
        int dot = filename.lastIndexOf('.');
        String extension = dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ALLOWED_AUDIO_EXTENSIONS.contains(extension);
    }

    private String normalizeSourceLanguage(String language) {
        if (language == null || language.isBlank() || "auto".equalsIgnoreCase(language.trim())) {
            return "auto";
        }
        String trimmed = language.trim();
        if (!LANGUAGE_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessException("Language must be a valid language code");
        }
        return trimmed.replace('_', '-').toLowerCase(Locale.ROOT);
    }

    private String normalizeTargetLanguage(String language) {
        if (language == null || language.isBlank() || "auto".equalsIgnoreCase(language.trim())) {
            throw new BusinessException("Target language must be a valid language code");
        }
        String trimmed = language.trim();
        if (!LANGUAGE_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessException("Language must be a valid language code");
        }
        return trimmed.replace('_', '-').toLowerCase(Locale.ROOT);
    }

    private String resolveEffectiveSource(String detectedLanguage, String fallbackSource) {
        if (detectedLanguage == null || detectedLanguage.isBlank()) {
            return fallbackSource;
        }
        String trimmed = detectedLanguage.trim();
        if ("auto".equalsIgnoreCase(trimmed) || !LANGUAGE_PATTERN.matcher(trimmed).matches()) {
            return fallbackSource;
        }
        return trimmed.replace('_', '-').toLowerCase(Locale.ROOT);
    }
}
