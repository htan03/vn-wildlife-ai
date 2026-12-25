package org.vnwildlife.backend.submission.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

// Spring Data tự sinh SQL từ tên hàm (derived query); dấu "_" nghĩa là đi vào quan hệ (User_Id = user.id).
public interface SubmissionRepository extends JpaRepository<Submission, UUID> {
    // "Đóng góp của tôi" (app): chỉ lấy đóng góp của người đang đăng nhập, có phân trang.
    Page<Submission> findByUser_Id(UUID userId, Pageable pageable);

    // Chi tiết đóng góp của tôi: thêm điều kiện user_id để người khác không xem được (chống IDOR -> 404).
    Optional<Submission> findByIdAndUser_Id(UUID id, UUID userId);

    // Chống gửi trùng: cùng người + cùng mã đóng góp trên thiết bị thì coi là một đóng góp (gửi lại an toàn).
    Optional<Submission> findByUser_IdAndClientSubmissionId(
            UUID userId,
            UUID clientSubmissionId
    );

    // Trang admin: lọc đóng góp theo trạng thái (Chờ xem xét / Đã duyệt / Đã từ chối), có phân trang.
    // @EntityGraph tải sẵn bằng JOIN các quan hệ mà bảng admin hiển thị (người gửi, loài dự đoán, loài xác nhận,
    // người duyệt). Không có nó, mỗi dòng phát thêm 3-4 câu SELECT (lỗi N+1, xem Bước 5 phần thông báo).
    @EntityGraph(attributePaths = {"user", "predictedSpecies", "confirmedSpecies", "reviewedBy"})
    Page<Submission> findByStatus(
            SubmissionStatus status,
            Pageable pageable
    );

    // Trang Tổng quan: đếm số đóng góp theo trạng thái (REQ-29).
    long countByStatus(SubmissionStatus status);

    // Trang Tổng quan: 10 đóng góp mới gửi nhất của một trạng thái, tải sẵn người gửi + loài dự đoán (tránh N+1).
    @EntityGraph(attributePaths = {"user", "predictedSpecies"})
    List<Submission> findTop10ByStatusOrderBySubmittedAtDescIdDesc(SubmissionStatus status);

    // Chống duyệt trùng (REQ-18): người này đã có đóng góp nào cùng ảnh, cùng loài xác nhận, ở trạng thái này chưa?
    // So ảnh bằng mã băm SHA-256: ảnh giống từng byte thì mã giống nhau.
    boolean existsByUser_IdAndImageSha256AndConfirmedSpecies_IdAndStatus(
            UUID userId, String imageSha256, UUID confirmedSpeciesId, SubmissionStatus status);

    //  Đọc kèm khóa (SELECT ... FOR UPDATE) trong transaction:  hai admin quyết định cùng 1 đóng góp phải lần lượt (REQ-19).
    @Lock(LockModeType.PESSIMISTIC_WRITE) // khóa bi quan để ghi
    @Query("select s from Submission s where s.id = :id") // Hibernate thêm FOR UPDATE vào câu SQL, giả định có tranh chấp khóa cho chắc
    Optional<Submission> findForUpdate(@Param("id") UUID id);
}
