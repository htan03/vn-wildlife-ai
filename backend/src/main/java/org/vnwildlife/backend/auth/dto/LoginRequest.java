package org.vnwildlife.backend.auth.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

public record LoginRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 72) String password
) {
    public LoginRequest {
        email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
    }

    @AssertTrue(message = "Mật khẩu không được vượt quá 72 byte UTF-8")
    @JsonIgnore
    public boolean isPasswordWithinByteLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) {
        //[Bảo mật] Client chỉ gửi email và password, không được tự gán role hoặc ID tài khoản.
        throw new IllegalArgumentException("Trường đăng nhập không được phép: " + name);
    }

    @Override
    public String toString() {
        //[Bảo mật]  Tránh lộ mật khẩu nếu DTO vô tình được ghi vào log khi gỡ lỗi.
        return "LoginRequest[email=" + email + ", password=<redacted>]";
    }
}
