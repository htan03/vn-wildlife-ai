package org.vnwildlife.backend.auth.service.imp;

import org.springframework.security.authentication.BadCredentialsException;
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
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenService tokens;
    //[Bảo mật] Chống tấn công timing
    private final String dummyPasswordHash;

    public AuthServiceImpl(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtTokenService tokens) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        // Mật khẩu giả dùng để email không tồn tại vẫn thực hiện kiểm tra BCrypt để hạn chế chênh lệch thời gian phản hồi.
        dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        // Kiểm tra yêu cầu có hợp lệ không
        if (request == null || request.email() == null || request.password() == null) {
            throw new BadCredentialsException("Email hoặc mật khẩu không hợp lệ, hoặc tài khoản không còn hoạt động");
        }

        var user = userRepository.findByEmailIgnoreCase(request.email()).orElse(null);
        // [Bảo mật] Chống tấn công timing
        String passwordHashed = dummyPasswordHash;
        if (user != null) {
            passwordHashed = user.getPasswordHash();
        }

        boolean passwordMatches = passwordEncoder.matches(request.password(), passwordHashed);

        // Kiểm tra user có tồn tại trong database không
        // [Bảo mật] Dùng cùng thông báo cho email sai, mật khẩu sai và tài khoản bị khóa.
        if (user == null || !passwordMatches || user.getStatus() != UserStatus.ACTIVE) {
            throw new BadCredentialsException("Email hoặc mật khẩu không hợp lệ, hoặc tài khoản không còn hoạt động");
        }

        var token = tokens.issue(user.getId());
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
        return userRepository.findById(authenticatedUserId)
                .filter(value -> value.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(() -> new BadCredentialsException("Tài khoản không còn hoạt động"));
    }
}
