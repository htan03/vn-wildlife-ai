package org.vnwildlife.backend.diary.dto;

import org.vnwildlife.backend.diary.entity.DiaryEntry;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.submission.entity.Submission;

import java.time.Instant;
import java.util.UUID;

// Một mục nhật ký gửi cho app. Không có tọa độ (NFR-03).
public record DiaryEntryResponse(
        UUID id,             // app gọi GET /api/me/diary/{id}
        UUID submissionId,   // để mở lại đóng góp gốc
        UUID speciesId,      // để mở trang Wiki của loài
        String speciesName,  // loài được admin xác nhận, không phải loài AI dự đoán
        Instant capturedAt,  // ngày quan sát = thời điểm chụp ảnh
        String imageUrl      // đường dẫn ảnh, app gọi kèm JWT
) {
    // Gọi TRONG transaction của service vì có đọc quan hệ LAZY
    public static DiaryEntryResponse from(DiaryEntry entry) {
        Submission submission = entry.getSubmission();
        Species species = submission.getConfirmedSpecies();
        return new DiaryEntryResponse(
                entry.getId(),
                submission.getId(),
                species.getId(),
                species.getDisplayName(),
                submission.getCapturedAt(),
                "/api/me/submissions/" + submission.getId() + "/image"
        );
    }
}