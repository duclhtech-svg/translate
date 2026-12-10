package com.example.translator.service.impl;

import com.example.translator.entity.TranslationJob;
import com.example.translator.repository.TranslationJobRepository;
import com.example.translator.service.FileStorageService;
import com.example.translator.service.TranslationEngine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
public class TranslationProcessor {
    private static final Logger log = LoggerFactory.getLogger(TranslationProcessor.class);
    private final TranslationJobRepository jobs;
    private final FileStorageService storage;
    private final TranslationEngine engine;
    private final TranslationJobStateService jobState;

    public TranslationProcessor(TranslationJobRepository jobs, FileStorageService storage, TranslationEngine engine,
                                TranslationJobStateService jobState) {
        this.jobs = jobs;
        this.storage = storage;
        this.engine = engine;
        this.jobState = jobState;
    }

    @Async("translationExecutor")
    public void process(UUID jobId, String contentType) {
        TranslationJob job = jobs.findById(jobId).orElse(null);
        if (job == null) {
            log.error("Translation job {} was not found after enqueue", jobId);
            return;
        }
        try {
            jobState.markProcessing(jobId);
            byte[] translated = engine.translate(storage.readRaw(job.getRawObjectKey()), job.getOriginalFilename(),
                    job.getSourceLanguage(), job.getTargetLanguage());
            String key = job.getId() + "/" + job.getOriginalFilename();
            storage.putTranslated(key, translated, contentType);
            jobState.markCompleted(jobId, key);
        } catch (Exception exception) {
            log.error("Translation job {} failed", jobId, exception);
            try {
                jobState.markFailed(jobId, exception.getMessage());
            } catch (Exception statusException) {
                log.error("Could not mark translation job {} as failed", jobId, statusException);
            }
        }
    }
}
