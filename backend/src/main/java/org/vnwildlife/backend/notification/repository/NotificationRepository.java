package org.vnwildlife.backend.notification.repository;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.notification.entity.Notification;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {

    // Màn hình danh sách: thông báo của tôi (theo user id), có phân trang, tải sẵn đóng góp + loài (EntityGraph xử lý N+1 qerry)
    @EntityGraph(attributePaths = {"submission", "submission.confirmedSpecies"})
    Page<Notification> findByUser_Id(UUID userId, Pageable pageable);

    // Màn hình chi tiết: chỉ lấy nếu là của tôi, Optional dạng hộp có thể null
    // Không dùng findById có sẵn từ JpaRepository, chống lỗi bảo mật IDOR, E404
    @EntityGraph(attributePaths = {"submission", "submission.confirmedSpecies"})
    Optional<Notification> findByIdAndUser_Id(UUID id, UUID userId);

    // Đếm thông báo chưa đọc của user
    long countByUser_IdAndReadAtIsNull(UUID userId);

    // Kiểm tra đóng góp này (theo submission_id) đã có thông báo chưa? true nếu rồi, false nếu chưa.
    boolean existsBySubmission_Id(UUID submissionId);

}
