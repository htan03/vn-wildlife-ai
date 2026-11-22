package org.vnwildlife.backend.submission.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.Optional;
import java.util.UUID;

public interface SubmissionRepository extends JpaRepository<Submission, UUID> {
    Page<Submission> findByUser_Id(UUID userId, Pageable pageable);
    Optional<Submission> findByIdAndUser_Id(UUID id, UUID userId);
    Optional<Submission> findByUser_IdAndClientSubmissionId(
            UUID userId,
            UUID clientSubmissionId
    );
    Page<Submission> findByStatus(
            SubmissionStatus status,
            Pageable pageable
    );
}
