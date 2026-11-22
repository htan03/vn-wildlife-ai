package org.vnwildlife.backend.submission.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record CreateSubmissionRequest(

        @NotNull(message = "Thiếu mã đóng góp trên thiết bị.")
        UUID clientSubmissionId,

        @NotNull(message = "Thiếu thời điểm chụp ảnh.")
        @PastOrPresent(message = "Thời điểm chụp không được ở tương lai.")
        Instant capturedAt,

        @NotBlank(message = "Thiếu phiên bản mô hình.")
        @Size(max = 100, message = "Phiên bản mô hình tối đa 100 ký tự.")
        String modelVersion,

        @NotBlank(message = "Thiếu mã lớp mô hình.")
        @Size(max = 100, message = "Mã lớp mô hình tối đa 100 ký tự.")
        String modelClassCode,

        @NotNull(message = "Thiếu điểm tin cậy.")
        @DecimalMin(value = "0.0", message = "Điểm tin cậy phải từ 0 đến 1.")
        @DecimalMax(value = "1.0", message = "Điểm tin cậy phải từ 0 đến 1.")
        BigDecimal confidence,

        @Valid
        SubmissionLocationRequest location

) {
    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) {
        // Không nhận userId, status, imageKey hoặc trường quản lý nội bộ từ client.
        throw new IllegalArgumentException("Trường metadata không được phép: " + name);
    }
}
