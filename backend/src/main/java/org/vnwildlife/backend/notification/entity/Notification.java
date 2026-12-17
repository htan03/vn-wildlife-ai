package org.vnwildlife.backend.notification.entity;
import jakarta.persistence.*;
import org.vnwildlife.backend.notification.enums.NotificationType;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.user.entity.User;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "notifications"
)

public class Notification {

    // 1. 6 BIẾN (id, user, submission, type, createdAt, readAt)
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // Cột user_id trong sql lấy biến java user (lấy cả object để sau này có thể gọi notification.getUser().getEmail().)
    @ManyToOne(fetch = FetchType.LAZY, optional = false) // optional = false: thông báo bắt buộc phải có người nhận
    @JoinColumn(name = "user_id", nullable = false, updatable = false) // nullable = false: cột không được rỗng, khớp với NOT NULL trong SQL. updatable = false: đã tạo không được đổi giá trị,Hibernate không đưa cột này vào câu UPDATE.
    private User user;

    // Một đóng góp có một thông báo
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false, updatable = false, unique = true)
    private Submission submission;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20, updatable = false)
    private NotificationType type;

    // Chỉ có 1 thời điểm tạo và thờ điểm tạo không bao giờ đổi
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // Biến này có null khi user chưa đọc
    @Column(name = "read_at")
    private Instant readAt;

    // 2. CONSTRUCTOR
    // JPA bắt buộc có constructor rỗng làm 2 việc:
    // tạo object rỗng bằng constructor, điền từng biến bằng giá trị từ các cộ.
    protected Notification() {
    }

    //Constructor nghiệp vụ: Thông báo luôn gửi cho chính người gửi đóng góp, không nhận tham số User
    public Notification(Submission submission, NotificationType type) {
        this.submission = submission;
        this.user = submission.getUser(); // Người nhận lấy từ chính đóng góp
        this.type = type;
    }

    // 3. BẮT ĐẦU BẰNG GHI THỜI ĐIỂM TẠO
    // Tự ghi thời điểm tạo, tự gọi ngay trước khi INSERT object vào DB
    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
    }

    // 4. CÁC HÀM NGHỆP VỤ
    // Kiểm tra thông báo đã đọc chưa?
    public boolean isRead() {
        return readAt != null;
    }

    // Chỉ chuyển Chưa đọc sang Đã đọc. Đã đọc rồi thì giữ nguyên thời điểm cũ.
    public boolean markRead() {
        if (readAt != null) return false;
        readAt = Instant.now();
        return true;
    }


    // 5. GETTER
    // Không có set vì các biến không cần truyền dữ liệu
    public UUID getId() {
        return id;
    }

    public User getUser() {
        return user;
    }

    public Submission getSubmission() {
        return submission;
    }

    public NotificationType getType() {
        return type;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getReadAt() {
        return readAt;
    }


}
