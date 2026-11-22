package org.vnwildlife.backend.submission.dto;

import java.time.Instant;
import java.util.UUID;

// Chỉ controller ADMIN được trả DTO này. Không thêm vị trí vào SubmissionResponse của người dùng.
public record AdminSubmissionResponse(SubmissionResponse submission, UUID userId, String userEmail,
                                      String userDisplayName, Location location) {
    public record Location(Double latitude, Double longitude, Double accuracyMeters, Instant recordedAt) {}
}
