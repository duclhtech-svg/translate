package com.example.translator.repository;

import com.example.translator.entity.TranslationJob;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TranslationJobRepository extends JpaRepository<TranslationJob, UUID> {
    List<TranslationJob> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    Optional<TranslationJob> findByIdAndOwnerId(UUID id, UUID ownerId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from TranslationJob job where job.id = :id and job.owner.id = :ownerId")
    Optional<TranslationJob> findOwnedForUpdate(@Param("id") UUID id, @Param("ownerId") UUID ownerId);
}
