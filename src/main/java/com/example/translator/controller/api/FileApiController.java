package com.example.translator.controller.api;

import com.example.translator.dto.TranslationResponse;
import com.example.translator.entity.AppUser;
import com.example.translator.service.TranslationService;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.MediaTypeFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.nio.charset.StandardCharsets;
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
                .map(job -> TranslationResponse.from(job, job.getTranslatedObjectKey() == null
                        ? null : downloadPath(job.getId())))
                .toList();
    }

    @GetMapping("/{jobId}")
    public TranslationResponse get(Authentication authentication, @PathVariable UUID jobId) {
        var job = translations.findOwned(jobId, currentUser.get(authentication));
        return TranslationResponse.from(job, job.getTranslatedObjectKey() == null ? null : downloadPath(jobId));
    }

    @GetMapping("/{jobId}/download")
    public ResponseEntity<byte[]> download(Authentication authentication, @PathVariable UUID jobId) {
        var job = translations.findOwned(jobId, currentUser.get(authentication));
        MediaType contentType = MediaTypeFactory.getMediaType(job.getOriginalFilename())
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, org.springframework.http.ContentDisposition
                        .attachment().filename(job.getOriginalFilename(), StandardCharsets.UTF_8).build().toString())
                .body(translations.download(job));
    }

    @DeleteMapping("/{jobId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(Authentication authentication, @PathVariable UUID jobId) {
        translations.delete(jobId, currentUser.get(authentication));
    }

    private String downloadPath(UUID jobId) {
        return "/api/translations/" + jobId + "/download";
    }
}
