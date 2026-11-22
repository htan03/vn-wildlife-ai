package org.vnwildlife.backend.submission.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;

import java.math.BigDecimal;
import java.time.Instant;

public record SubmissionLocationRequest(
        @NotNull(message = "Thiếu vĩ độ.")
        @DecimalMin(value = "-90.0", message = "Vĩ độ phải từ -90 đến 90.")
        @DecimalMax(value = "90.0", message = "Vĩ độ phải từ -90 đến 90.")
        BigDecimal latitude,

        @NotNull(message = "Thiếu kinh độ.")
        @DecimalMin(value = "-180.0", message = "Kinh độ phải từ -180 đến 180.")
        @DecimalMax(value = "180.0", message = "Kinh độ phải từ -180 đến 180.")
        BigDecimal longitude,

        @DecimalMin(value = "0.0", message = "Độ chính xác GPS không được âm.")
        BigDecimal accuracyMeters,

        @NotNull(message = "Thiếu thời điểm lấy vị trí.")
        @PastOrPresent(message = "Thời điểm lấy vị trí không được ở tương lai.")
        Instant recordedAt

) {
    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) {
        throw new IllegalArgumentException("Trường vị trí không được phép: " + name);
    }
}
