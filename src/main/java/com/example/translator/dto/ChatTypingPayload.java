package com.example.translator.dto;

import java.util.UUID;

public record ChatTypingPayload(String type, UUID senderId, String senderName, boolean typing) {}
