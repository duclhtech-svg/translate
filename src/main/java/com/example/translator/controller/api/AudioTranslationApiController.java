package com.example.translator.controller.api;

import com.example.translator.dto.AudioCaptionChatRequest;
import com.example.translator.dto.AudioTranslationResponse;
import com.example.translator.service.AudioTranslationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import java.util.UUID;

@RestController
@RequestMapping("/api/audio-translations")
@Validated
public class AudioTranslationApiController {
    private final AudioTranslationService audioTranslations;
    private final CurrentUserResolver currentUser;

    public AudioTranslationApiController(AudioTranslationService audioTranslations, CurrentUserResolver currentUser) {
        this.audioTranslations = audioTranslations;
        this.currentUser = currentUser;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AudioTranslationResponse transcribeAndTranslate(
            Authentication authentication,
            @RequestPart("audio") MultipartFile audio,
            @RequestParam(defaultValue = "auto") String sourceLanguage,
            @RequestParam @NotBlank String targetLanguage,
            @RequestParam(required = false) UUID roomId,
            @RequestParam(defaultValue = "false") boolean postToChat) {
        return audioTranslations.transcribeAndTranslate(
                audio, sourceLanguage, targetLanguage, roomId, currentUser.get(authentication), postToChat);
    }

    @PostMapping("/chat")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void postCaptionToChat(Authentication authentication, @Valid @RequestBody AudioCaptionChatRequest request) {
        audioTranslations.postCaptionToChat(
                request.roomId(), currentUser.get(authentication), request.transcript(), request.sourceLanguage());
    }
}
