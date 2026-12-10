package com.example.translator.service.impl;

import com.example.translator.entity.TranslationJob;
import com.example.translator.entity.TranslationStatus;
import com.example.translator.exception.ResourceNotFoundException;
import com.example.translator.repository.TranslationJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
public class TranslationJobStateService {
    private final TranslationJobRepository jobs;
    public TranslationJobStateService(TranslationJobRepository jobs) { this.jobs = jobs; }

    @Transactional
    public void markProcessing(UUID jobId) {
        TranslationJob job = find(jobId);
        job.setStatus(TranslationStatus.PROCESSING);
        job.setFailureReason(null);
    }

    @Transactional
    public void markCompleted(UUID jobId, String translatedObjectKey) {
        TranslationJob job = find(jobId);
        job.setTranslatedObjectKey(translatedObjectKey);
        job.setFailureReason(null);
        job.setStatus(TranslationStatus.COMPLETED);
    }

    @Transactional
    public void markFailed(UUID jobId, String reason) {
        TranslationJob job = find(jobId);
        String failure = reason == null || reason.isBlank() ? "Translation failed" : reason;
        job.setFailureReason(failure.substring(0, Math.min(failure.length(), 1000)));
        job.setStatus(TranslationStatus.FAILED);
    }

    private TranslationJob find(UUID jobId) {
        return jobs.findById(jobId).orElseThrow(() -> new ResourceNotFoundException("Translation job not found"));
    }
}
