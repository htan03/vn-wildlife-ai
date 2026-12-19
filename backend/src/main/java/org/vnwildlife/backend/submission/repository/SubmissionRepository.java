package org.vnwildlife.backend.submission.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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

    //  Đọc kèm khóa (SELECT ... FOR UPDATE) trong transaction:  hai admin quyết định cùng 1 đóng góp phải lần lượt (REQ-19).
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khóa bi quan để ghi
    @Query("select s from Submission s where s.id = :id") // Hibernate thêm FOR UPDATE vào câu SQL, giả định có tranh chấp khóa cho chắc
    Optional<Submission> findForUpdate(@Param("id") UUID id);
}
