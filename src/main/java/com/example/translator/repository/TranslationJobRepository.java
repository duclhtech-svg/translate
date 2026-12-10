package com.example.translator.repository;

import com.example.translator.entity.TranslationJob;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TranslationJobRepository extends JpaRepository<TranslationJob, UUID> {
    List<TranslationJob> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    Optional<TranslationJob> findByIdAndOwnerId(UUID id, UUID ownerId);
}
