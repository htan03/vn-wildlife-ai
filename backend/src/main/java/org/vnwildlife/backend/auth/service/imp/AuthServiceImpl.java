package org.vnwildlife.backend.auth.service.imp;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.vnwildlife.backend.auth.dto.LoginRequest;
import org.vnwildlife.backend.auth.dto.LoginResponse;
import org.vnwildlife.backend.auth.service.AuthService;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class AuthServiceImpl implements AuthService {
    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;
    //[Bảo mật] Chống tấn công timing
    private final String dummyPasswordHash;

    public AuthServiceImpl(UserRepository users, PasswordEncoder passwordEncoder, JwtTokenService tokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        // Email không tồn tại vẫn thực hiện kiểm tra BCrypt để hạn chế chênh lệch thời gian phản hồi.
        dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        var user = users.findByEmailIgnoreCase(request.email()).orElse(null);
        boolean passwordMatches = passwordEncoder.matches(request.password(),
                user == null ? dummyPasswordHash : user.getPasswordHash());
        //[Bảo mật] Email sai và mật khẩu sai dùng chung một thông báo (E103), để không lộ email nào đã đăng ký.
        if (user == null || !passwordMatches) {
            throw new BadCredentialsException("Email hoặc mật khẩu không hợp lệ");
        }
        // Đúng email và mật khẩu nhưng bị khóa -> báo rõ (E117), không cấp token.
        // Phải đứng SAU bước trên: người không biết mật khẩu không được biết tài khoản đang bị khóa.
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new LockedException("Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên.");
        }
        var token = tokens.issue(user.getId(), user.getTokenVersion());
        return new LoginResponse(token.value(), "Bearer", token.expiresIn(), token.expiresAt(), UserResponse.from(user));
    }

    @Override
    public UserResponse getCurrentUser(UUID authenticatedUserId) {
        return UserResponse.from(requireActiveUser(authenticatedUserId));
    }

    @Override
    @Transactional
    public UserResponse updateDisplayName(UUID authenticatedUserId, String displayName) {
        var user = requireActiveUser(authenticatedUserId);
        // Entity thuộc giao dịch hiện tại nên Hibernate tự ghi cột tên khi giao dịch hoàn tất.
        user.changeDisplayName(displayName);
        return UserResponse.from(user);
    }

    private User requireActiveUser(UUID authenticatedUserId) {
        return users.findById(authenticatedUserId)
                .filter(value -> value.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new BadCredentialsException("Tài khoản không còn hoạt động"));
    }
}
