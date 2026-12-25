package org.vnwildlife.backend.auth;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

import java.util.UUID;

/**
 * "Thẻ người dùng" mà Spring Security giữ trong suốt một request đã đăng nhập.
 *
 * - Kế thừa User CỦA SPRING SECURITY (đã có sẵn email, mật khẩu, quyền ROLE_...).
 * - Thêm 1 thứ Spring không có: id (UUID) của người dùng trong DB.
 *
 * JwtAuthenticationFilter tạo object này sau khi kiểm tra JWT hợp lệ.
 * Controller lấy ra bằng @AuthenticationPrincipal UserPrincipal principal,
 * rồi gọi principal.getId() để biết "tôi là ai" (dùng cho các API /api/me/...).
 */
public class UserPrincipal extends User { // Kế thừa mở rộng từ User của Spring Security
    private final UUID id;
    // Phiên bản token lúc đăng nhập, để phát hiện phiên đã bị thu hồi (REQ-25).
    private final int tokenVersion;

    // Constructor tạo object UserPrincipal, nhận 1 user từ db (entity), rồi tạo ra 1 thẻ đăng nhập
    // để Spring Security dùng trong suốt request.
    public UserPrincipal(org.vnwildlife.backend.user.entity.User user) {
        super(user.getEmail(), user.getPasswordHash(),
                AuthorityUtils.createAuthorityList("ROLE_" + user.getRole().name()));
        this.id = user.getId();
        this.tokenVersion = user.getTokenVersion();
    }

    // Id để lọc dữ liệu của tôi (chống IDOR).
    public UUID getId() {
        return id;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }
}
