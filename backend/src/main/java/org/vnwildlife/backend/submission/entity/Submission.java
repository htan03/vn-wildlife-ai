package org.vnwildlife.backend.submission.entity;

import jakarta.persistence.*;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.user.entity.User;

import java.time.Instant;
import java.util.UUID;


@Entity
@Table(
        // tên bảng trong db là submissions
        name = "submissions",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_submissions_user_client",
                columnNames = {"user_id", "client_submission_id"}
        )
)
public class Submission {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "client_submission_id", nullable = false, updatable = false)
    private UUID clientSubmissionId;
    // FetchType.LAZY: chưa tải toàn bộ thông tin user, species, tăng tốc độ truy vấn
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Column(name = "image_key", nullable = false, length = 255, updatable = false)
    private String imageKey;

    @Column(name = "image_sha256", nullable = false, length = 64, updatable = false)
    private String imageSha256;

    // Băm metadata đã chuẩn hóa để so sánh retry mà không mất độ chính xác BigDecimal/Instant.
    // Cho phép null cho bản ghi từ phiên bản cũ; service có nhánh đối chiếu dữ liệu cũ.
    @Column(name = "metadata_sha256", length = 64, updatable = false)
    private String metadataSha256;

    @Column(name = "captured_at", nullable = false, updatable = false)
    private Instant capturedAt;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(name = "model_version", nullable = false, length = 100, updatable = false)
    private String modelVersion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "predicted_species_id", nullable = false, updatable = false)
    private Species predictedSpecies;

    @Column(name = "confidence", nullable = false, updatable = false)
    private Double confidence;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_species_id")
    private Species confirmedSpecies;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private SubmissionStatus status = SubmissionStatus.PENDING_REVIEW;

    // Lý do từ chối: 5–500 ký tự, chỉ có khi status = REJECTED
    @Column(name = "rejection_reason", length = 500)
    private String rejectionReason;

    // Quản trị viên đã ra quyết định.
    // LAZY: khi tải đóng góp, chưa tải luôn thông tin admin (đa số màn hình không cần).
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    public Submission() {
    }

    @PrePersist
    protected void onCreate() {
        submittedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getClientSubmissionId() {
        return clientSubmissionId;
    }

    public void setClientSubmissionId(UUID clientSubmissionId) {
        this.clientSubmissionId = clientSubmissionId;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getImageKey() {
        return imageKey;
    }

    public void setImageKey(String imageKey) {
        this.imageKey = imageKey;
    }

    public String getImageSha256() {
        return imageSha256;
    }

    public void setImageSha256(String imageSha256) {
        this.imageSha256 = imageSha256;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public String getMetadataSha256() { return metadataSha256; }
    public void setMetadataSha256(String metadataSha256) { this.metadataSha256 = metadataSha256; }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public void setModelVersion(String modelVersion) {
        this.modelVersion = modelVersion;
    }

    public Species getPredictedSpecies() {
        return predictedSpecies;
    }

    public void setPredictedSpecies(Species predictedSpecies) {
        this.predictedSpecies = predictedSpecies;
    }

    public Double getConfidence() {
        return confidence;
    }

    public void setConfidence(Double confidence) {
        this.confidence = confidence;
    }

    public Species getConfirmedSpecies() {
        return confirmedSpecies;
    }

    public void setConfirmedSpecies(Species confirmedSpecies) {
        this.confirmedSpecies = confirmedSpecies;
    }

    public SubmissionStatus getStatus() {
        return status;
    }

    public void setStatus(SubmissionStatus status) {
        this.status = status;
    }

    public String getRejectionReason() { return rejectionReason; }

    public User getReviewedBy() { return reviewedBy; }

    public Instant getReviewedAt() { return reviewedAt; }

    // Gom "ra quyết định" vào 1 hàm thay vì 4 setter rời rạc, để 4 trường luôn cập nhật cùng nhau khi đóng gói
    // không ai có thể đổi status mà quên ghi người duyệt và thời điểm.
    public void approve(Species confirmed, User admin) {
        this.status = SubmissionStatus.APPROVED;
        this.confirmedSpecies = confirmed;
        this.reviewedBy = admin;
        this.reviewedAt = Instant.now();
    }

    public void reject(String reason, User admin) {
        this.status = SubmissionStatus.REJECTED;
        this.rejectionReason = reason;
        this.reviewedBy = admin;
        this.reviewedAt = Instant.now();
    }
}
