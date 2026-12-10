package com.example.translator.service;

public interface TranslationEngine {
    byte[] translate(byte[] source, String filename, String sourceLanguage, String targetLanguage) throws Exception;
}
