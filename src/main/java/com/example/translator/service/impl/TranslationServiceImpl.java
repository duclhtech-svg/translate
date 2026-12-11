package com.example.translator.service.impl;

import com.example.translator.entity.AppUser;
import com.example.translator.entity.TranslationJob;
import com.example.translator.entity.TranslationStatus;
import com.example.translator.exception.BusinessException;
import com.example.translator.exception.ResourceNotFoundException;
import com.example.translator.repository.TranslationJobRepository;
import com.example.translator.service.FileStorageService;
import com.example.translator.service.TranslationService;
import com.example.translator.util.FileParser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class TranslationServiceImpl implements TranslationService {
    private final TranslationJobRepository jobs;
    private final FileStorageService storage;
    private final TranslationProcessor processor;

    public TranslationServiceImpl(TranslationJobRepository jobs, FileStorageService storage, TranslationProcessor processor) {
        this.jobs = jobs;
        this.storage = storage;
        this.processor = processor;
    }

    @Override
    @Transactional
    public TranslationJob submit(AppUser owner, MultipartFile file, String sourceLanguage, String targetLanguage) {
        if (file == null || file.isEmpty()) throw new BusinessException("A non-empty file is required");
        String filename = FileParser.safeFilename(file.getOriginalFilename());
        FileParser.requireSupported(filename);
        String source = languageCode(sourceLanguage);
        String target = languageCode(targetLanguage);
        if (source.equals(target)) throw new BusinessException("Source and target languages must be different");
        String objectKey = UUID.randomUUID() + "/" + filename;
        String contentType = file.getContentType() == null ? "application/octet-stream" : file.getContentType();
        try (var input = file.getInputStream()) {
            storage.putRaw(objectKey, input, file.getSize(), contentType);
        } catch (java.io.IOException exception) {
            throw new BusinessException("Could not read uploaded file", exception);
        }
        TranslationJob job = jobs.save(new TranslationJob(owner, filename, objectKey, source, target));
        UUID jobId = job.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                processor.process(jobId, contentType);
            }
        });
        return job;
    }

    private String languageCode(String language) {
        if ("auto".equalsIgnoreCase(language)) return "auto";
        if (language == null || !language.matches("[a-zA-Z]{2,3}([_-][a-zA-Z]{2,4})?")) {
            throw new BusinessException("Language must be a valid language code");
        }
        return language.replace('_', '-').toLowerCase(Locale.ROOT);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TranslationJob> findForUser(AppUser owner) {
        return jobs.findAllByOwnerIdOrderByCreatedAtDesc(owner.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public TranslationJob findOwned(UUID jobId, AppUser owner) {
        return jobs.findByIdAndOwnerId(jobId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Translation job not found"));
    }

    @Override
    public byte[] download(TranslationJob job) {
        if (job.getTranslatedObjectKey() == null) throw new BusinessException("Translation is not complete");
        return storage.readTranslated(job.getTranslatedObjectKey());
    }

    @Override
    @Transactional
    public void delete(UUID jobId, AppUser owner) {
        TranslationJob job = jobs.findOwnedForUpdate(jobId, owner.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Translation job not found"));
        if (job.getStatus() == TranslationStatus.PENDING || job.getStatus() == TranslationStatus.PROCESSING) {
            throw new BusinessException("Cannot delete a translation while it is pending or processing");
        }
        if (job.getTranslatedObjectKey() != null) {
            storage.deleteTranslated(job.getTranslatedObjectKey());
        }
        storage.deleteRaw(job.getRawObjectKey());
        jobs.delete(job);
    }
}
