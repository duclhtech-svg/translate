package com.example.translator.service;

import java.io.InputStream;

public interface FileStorageService {
    void putRaw(String objectKey, InputStream input, long size, String contentType);
    byte[] readRaw(String objectKey);
    void putTranslated(String objectKey, byte[] content, String contentType);
    byte[] readTranslated(String objectKey);
    void deleteRaw(String objectKey);
    void deleteTranslated(String objectKey);
}
