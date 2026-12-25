package org.vnwildlife.backend.map.dto;

import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;

import java.time.Instant;
import java.util.UUID;

// Một điểm trên Bản đồ nội bộ (REQ-28). CHỈ trả cho ADMIN vì có tọa độ chính xác (NFR-03).
public record MapObservationResponse(
        UUID submissionId,     // mã đóng góp, để mở trang chi tiết
        UUID speciesId,        // để lọc theo loài
        String speciesName,    // loài admin xác nhận
        Instant capturedAt,    // ngày quan sát
        String senderName,
        double latitude,
        double longitude,
        Double accuracyMeters  // có thể null: điện thoại không cho biết độ chính xác
) {
    // Gọi TRONG transaction của service vì có đọc quan hệ LAZY
    public static MapObservationResponse from(SubmissionLocation location) {
        Submission submission = location.getSubmission();
        Species species = submission.getConfirmedSpecies();
        return new MapObservationResponse(
                submission.getId(),
                species.getId(),
                species.getDisplayName(),
                submission.getCapturedAt(),
                submission.getUser().getDisplayName(),
                location.getLatitude(),
                location.getLongitude(),
                location.getAccuracyMeters()
        );
    }
}
