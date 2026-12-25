package org.vnwildlife.backend.dashboard.dto;

import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.submission.entity.Submission;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

// Một dòng trong bảng "Những ghi nhận mới". Tên các ô phải khớp với dashboard.html.
public record PendingSubmissionRow(
        UUID id,                  // để mở trang chi tiết và tìm theo mã
        String referenceCode,     // mã rút gọn: 8 ký tự đầu của id
        String imageUrl,
        String predictedName,     // loài AI dự đoán
        String senderName,
        String capturedAtLabel,   // lúc chụp, giờ Việt Nam
        String confidencePercent, // ví dụ "79,5"
        boolean attention         // true = thuộc bộ lọc "Cần chú ý"
) {
    // Điểm tin cậy dưới mức này thì cần chú ý (REQ-29)
    private static final double ATTENTION_CONFIDENCE = 0.80;

    // DB lưu giờ UTC, trang web hiện giờ Việt Nam
    private static final DateTimeFormatter CAPTURED_AT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    // Gọi TRONG transaction của service vì có đọc quan hệ LAZY
    public static PendingSubmissionRow from(Submission submission) {
        Species predicted = submission.getPredictedSpecies();
        boolean attention = submission.getConfidence() < ATTENTION_CONFIDENCE
                || predicted.isSensitive();
        return new PendingSubmissionRow(
                submission.getId(),
                submission.getId().toString().substring(0, 8).toUpperCase(Locale.ROOT),
                "/api/admin/submissions/" + submission.getId() + "/image",
                predicted.getDisplayName(),
                submission.getUser().getDisplayName(),
                CAPTURED_AT.format(submission.getCapturedAt()),
                String.format(Locale.forLanguageTag("vi-VN"), "%.1f", submission.getConfidence() * 100),
                attention
        );
    }
}
