package com.example.translator.controller.api;

import com.example.translator.dto.TranslationResponse;
import com.example.translator.entity.AppUser;
import com.example.translator.service.TranslationService;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/translations")
@Validated
public class FileApiController {
    private final TranslationService translations;
    private final CurrentUserResolver currentUser;

    public FileApiController(TranslationService translations, CurrentUserResolver currentUser) {
        this.translations = translations;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TranslationResponse upload(Authentication authentication, @RequestPart("file") MultipartFile file,
                                      @RequestParam(defaultValue = "auto") @NotBlank String sourceLanguage,
                                      @RequestParam @NotBlank String targetLanguage) {
        AppUser user = currentUser.get(authentication);
        var job = translations.submit(user, file, sourceLanguage, targetLanguage);
        return TranslationResponse.from(job, null);
    }

    @GetMapping
    public List<TranslationResponse> list(Authentication authentication) {
        AppUser user = currentUser.get(authentication);
        return translations.findForUser(user).stream()
                .map(job -> TranslationResponse.from(job, job.getTranslatedObjectKey() == null ? null : translations.downloadUrl(job)))
                .toList();
    }

    @GetMapping("/{jobId}")
    public TranslationResponse get(Authentication authentication, @PathVariable UUID jobId) {
        var job = translations.findOwned(jobId, currentUser.get(authentication));
        return TranslationResponse.from(job, job.getTranslatedObjectKey() == null ? null : translations.downloadUrl(job));
    }

    @GetMapping("/{jobId}/download")
    public ResponseEntity<Void> download(Authentication authentication, @PathVariable UUID jobId) {
        var job = translations.findOwned(jobId, currentUser.get(authentication));
        return ResponseEntity.status(HttpStatus.FOUND)
                .header(HttpHeaders.LOCATION, translations.downloadUrl(job))
                .build();
    }
}
