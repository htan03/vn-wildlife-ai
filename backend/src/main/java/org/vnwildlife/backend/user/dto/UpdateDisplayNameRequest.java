package org.vnwildlife.backend.user.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateDisplayNameRequest(@NotBlank @Size(max = 100) String displayName) {
    public UpdateDisplayNameRequest {
        displayName = displayName == null ? null : displayName.strip();
    }

    // Form cá nhân chỉ sửa tên. Báo lỗi nếu client gửi thêm ID, email hoặc quyền.
    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) {
        throw new IllegalArgumentException("Trường không được phép: " + name);
    }
}
