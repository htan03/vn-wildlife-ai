package org.vnwildlife.backend.user.dto;

import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;

import java.time.Instant;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String email,
        String displayName,
        UserRole role,
        UserStatus status,
        Instant createdAt,
        String avatarUrl

) {
    public static UserResponse from(User user) {
        return from(user, "/api/me/avatar");
    }

    public static UserResponse forAdmin(User user) {
        return from(user, "/api/admin/users/" + user.getId() + "/avatar");
    }

    private static UserResponse from(User user, String avatarUrl) {
        return new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getRole(),
                user.getStatus(),
                user.getCreatedAt(),
                // Null báo cho giao diện dùng ảnh mặc định, không để lộ tên file trên ổ đĩa.
                user.getAvatarImageKey() == null ? null : avatarUrl
        );
    }
}
