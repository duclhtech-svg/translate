package com.example.translator.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record ChatMessagePayload(UUID id, UUID roomId, UUID senderId, String senderName, String content,
                                 String originalLanguage,
                                 Map<String, String> translations, Instant sentAt) {}
