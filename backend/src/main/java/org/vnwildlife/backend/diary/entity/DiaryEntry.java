package org.vnwildlife.backend.diary.entity;

import jakarta.persistence.*;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.user.entity.User;
import java.time.Instant;

import java.util.UUID;

// Một mục nhật ký = một đóng góp đã được duyệt (REQ-21).
// Ảnh, loài, ngày chụp KHÔNG chép sang đây mà đọc từ đóng góp, để không có 2 bản dữ liệu lệch nhau.
@Entity
@Table(
        name = "diary_entries"
)
public class DiaryEntry {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    //Chủ nhật ký
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    // Mỗi đóng góp có tối đa một mục nhật ký -> unique
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "submission_id", nullable = false, updatable = false, unique = true)
    private Submission submission;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    // JPA cần constructor rỗng
    protected DiaryEntry() {
    }

    // Chủ nhật ký luôn là người gửi đóng góp nên không nhận tham số User
    public DiaryEntry(Submission submission) {
        this.submission = submission;
        this.user = submission.getUser();
    }

    @PrePersist
    protected void onCreate() {
        createdAt = Instant.now();
    }

    public UUID getId() { return id; }

    public User getUser() { return user; }

    public Submission getSubmission() { return submission; }

    public Instant getCreatedAt() { return createdAt; }

}
