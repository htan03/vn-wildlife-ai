package org.vnwildlife.backend.submission.dto;

import java.time.Instant;
import java.util.UUID;

// Chỉ controller ADMIN được trả DTO này. Không thêm vị trí vào SubmissionResponse của người dùng.
// Bọc SubmissionResponse (dữ liệu chung) và thêm phần chỉ admin được thấy: người gửi, vị trí GPS, thông tin quyết định.
public record AdminSubmissionResponse(SubmissionResponse submission, UUID userId, String userEmail,
                                      String userDisplayName, Location location,
                                      // Thông tin quyết định (REQ-18): null khi đóng góp còn chờ duyệt.
                                      String rejectionReason,      // chỉ có khi bị từ chối
                                      String reviewerDisplayName,  // admin đã duyệt/từ chối
                                      Instant reviewedAt) {        // thời điểm quyết định
    // Vị trí GPS riêng tư: chỉ admin thấy, không bao giờ trả cho app người dùng.
    public record Location(Double latitude, Double longitude, Double accuracyMeters, Instant recordedAt) {}
}
