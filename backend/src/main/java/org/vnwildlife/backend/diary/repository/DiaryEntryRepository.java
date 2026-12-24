package org.vnwildlife.backend.diary.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.diary.entity.DiaryEntry;

import java.util.Optional;
import java.util.UUID;

public interface DiaryEntryRepository extends JpaRepository<DiaryEntry, UUID> {

    // Danh sách nhật ký của tôi, tải sẵn đóng góp + loài xác nhận (tránh N+1)
    @EntityGraph(attributePaths = {"submission", "submission.confirmedSpecies"})
    Page<DiaryEntry> findByUser_Id(UUID userId, Pageable pageable);

    // Chi tiết: chỉ lấy nếu là của tôi (chống IDOR, E405)
    @EntityGraph(attributePaths = {"submission", "submission.confirmedSpecies"})
    Optional<DiaryEntry> findByIdAndUser_Id(UUID id, UUID userId);

    // Đóng góp này đã có mục nhật ký chưa?
    boolean existsBySubmission_Id(UUID submissionId);
}