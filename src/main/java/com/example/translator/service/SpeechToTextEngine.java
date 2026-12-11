package com.example.translator.service;

import com.example.translator.dto.SpeechTranscription;

public interface SpeechToTextEngine {
    SpeechTranscription transcribe(byte[] audioBytes, String filename, String contentType, String sourceLanguage);
}
