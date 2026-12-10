package com.example.translator.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "translation_jobs")
public class TranslationJob {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "owner_id", nullable = false)
    private AppUser owner;

    @Column(nullable = false, length = 255)
    private String originalFilename;

    @Column(nullable = false, length = 512)
    private String rawObjectKey;

    @Column(length = 512)
    private String translatedObjectKey;

    @Column(nullable = false, length = 12)
    private String sourceLanguage;

    @Column(nullable = false, length = 12)
    private String targetLanguage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TranslationStatus status = TranslationStatus.PENDING;

    @Column(length = 1000)
    private String failureReason;

    @Column(nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    private Instant updatedAt = Instant.now();

    protected TranslationJob() {}

    public TranslationJob(AppUser owner, String originalFilename, String rawObjectKey,
                          String sourceLanguage, String targetLanguage) {
        this.owner = owner;
        this.originalFilename = originalFilename;
        this.rawObjectKey = rawObjectKey;
        this.sourceLanguage = sourceLanguage;
        this.targetLanguage = targetLanguage;
    }

    @PreUpdate
    void touch() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public AppUser getOwner() { return owner; }
    public String getOriginalFilename() { return originalFilename; }
    public String getRawObjectKey() { return rawObjectKey; }
    public String getTranslatedObjectKey() { return translatedObjectKey; }
    public String getSourceLanguage() { return sourceLanguage; }
    public String getTargetLanguage() { return targetLanguage; }
    public TranslationStatus getStatus() { return status; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setStatus(TranslationStatus status) { this.status = status; }
    public void setTranslatedObjectKey(String translatedObjectKey) { this.translatedObjectKey = translatedObjectKey; }
    public void setFailureReason(String failureReason) { this.failureReason = failureReason; }
}
