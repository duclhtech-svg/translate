package com.example.translator.service;

import com.example.translator.dto.AudioTranslationResponse;
import com.example.translator.entity.AppUser;
import org.springframework.web.multipart.MultipartFile;
import java.util.UUID;

public interface AudioTranslationService {
    AudioTranslationResponse transcribeAndTranslate(MultipartFile audio, String sourceLanguage, String targetLanguage,
                                                    UUID roomId, AppUser user, boolean postToChat);

    void postCaptionToChat(UUID roomId, AppUser user, String transcript, String sourceLanguage);
}
