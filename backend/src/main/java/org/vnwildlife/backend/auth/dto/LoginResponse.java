package org.vnwildlife.backend.auth.dto;

import org.vnwildlife.backend.user.dto.UserResponse;

import java.time.Instant;

// Token chỉ chứa thông tin xác thực cần thiết; dữ liệu tài khoản dùng lại DTO không có mật khẩu.
public record LoginResponse(String accessToken, String tokenType, long expiresIn,
                            Instant expiresAt, UserResponse user, String refreshToken, Instant refreshExpiresAt) {
}
