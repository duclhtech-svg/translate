package com.example.translator.service;

import com.example.translator.entity.AppUser;
import com.example.translator.entity.TranslationJob;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.UUID;

public interface TranslationService {
    TranslationJob submit(AppUser owner, MultipartFile file, String sourceLanguage, String targetLanguage);
    List<TranslationJob> findForUser(AppUser owner);
    TranslationJob findOwned(UUID jobId, AppUser owner);
    byte[] download(TranslationJob job);
    void delete(UUID jobId, AppUser owner);
}
