package org.vnwildlife.backend.auth.service;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.vnwildlife.backend.auth.dto.LoginResponse;
import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Service
public class RefreshSessionService {
    private static final Duration LIFETIME = Duration.ofDays(7);
    private final SecureRandom random = new SecureRandom();
    private final RefreshSessionRepository sessions;
    private final UserRepository users;
    private final JwtTokenService tokens;

    public RefreshSessionService(RefreshSessionRepository sessions, UserRepository users, JwtTokenService tokens) {
        this.sessions = sessions;
        this.users = users;
        this.tokens = tokens;
    }

    @Transactional
    public LoginResponse start(User user) {
        var now = Instant.now();
        sessions.deleteByUserIdAndExpiresAtLessThanEqual(user.getId(), now);
        var session = new RefreshSession(UUID.randomUUID(), user.getId(), user.getTokenVersion(), now.plus(LIFETIME).truncatedTo(ChronoUnit.SECONDS));
        return rotate(session, user);
    }

    @Transactional
    public LoginResponse refresh(String token) {
        // Khóa phiên trong giao dịch để hai yêu cầu không thể dùng cùng một refresh token.
        var session = matchingSession(token).filter(value -> value.expiresAt.isAfter(Instant.now()))
                .orElseThrow(RefreshSessionService::expired);
        var user = users.findById(session.userId)
                .filter(value -> value.getStatus() == UserStatus.ACTIVE
                        && value.getTokenVersion() == session.tokenVersion)
                .orElseThrow(RefreshSessionService::expired);
        return rotate(session, user);
    }

    @Transactional
    public void logout(String token) {
        matchingSession(token).ifPresent(sessions::delete);
    }

    private LoginResponse rotate(RefreshSession session, User user) {
        var bytes = new byte[32];
        random.nextBytes(bytes);
        var secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        // Chỉ lưu giá trị băm của bí mật ngẫu nhiên, không lưu token dùng được.
        session.secretHash = digest(secret);
        sessions.save(session);
        var access = tokens.issue(user.getId(), user.getTokenVersion());
        return new LoginResponse(access.value(), "Bearer", access.expiresIn(), access.expiresAt(),
                UserResponse.from(user), session.id + "." + secret, session.expiresAt);
    }

    private Optional<RefreshSession> matchingSession(String token) {
        if (!token.matches("[0-9a-f-]{36}\\.[A-Za-z0-9_-]{43}")) return Optional.empty();
        UUID id;
        try {
            id = UUID.fromString(token.substring(0, 36));
        } catch (IllegalArgumentException error) {
            return Optional.empty();
        }
        var hash = digest(token.substring(37)).getBytes(StandardCharsets.US_ASCII);
        return sessions.lockById(id).filter(session -> MessageDigest.isEqual(
                hash, session.secretHash.getBytes(StandardCharsets.US_ASCII)));
    }

    private static String digest(String secret) {
        try {
            var hash = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.US_ASCII));
            return Base64.getEncoder().encodeToString(hash);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("Không khởi tạo được hàm băm refresh token", error);
        }
    }

    private static BadCredentialsException expired() {
        return new BadCredentialsException("Phiên làm mới không hợp lệ hoặc đã hết hạn. Vui lòng đăng nhập lại.");
    }
}
