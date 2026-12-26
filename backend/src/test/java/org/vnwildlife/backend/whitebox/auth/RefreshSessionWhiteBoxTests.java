package org.vnwildlife.backend.whitebox.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.auth.dto.LoginResponse;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.auth.service.RefreshSession;
import org.vnwildlife.backend.auth.service.RefreshSessionRepository;
import org.vnwildlife.backend.auth.service.RefreshSessionService;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

// Kiểm thử đường đi của RefreshSessionService: refresh (WB-23) và logout (WB-24).
class RefreshSessionWhiteBoxTests {
    private static final String EXPIRED = "Phiên làm mới không hợp lệ hoặc đã hết hạn. Vui lòng đăng nhập lại.";

    private RefreshSessionRepository sessions;
    private UserRepository users;
    private RefreshSessionService service;
    private User user;
    private RefreshSession session;
    private LoginResponse login;

    @BeforeEach
    void setUp() {
        sessions = mock(RefreshSessionRepository.class);
        users = mock(UserRepository.class);
        JwtTokenService tokens = mock(JwtTokenService.class);
        when(tokens.issue(any(), anyInt()))
                .thenReturn(new JwtTokenService.IssuedToken("jwt", Instant.now().plusSeconds(900), 900));
        service = new RefreshSessionService(sessions, users, tokens);

        user = new User("user01@vnwildlife.test", "unused-hash", "An");
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        when(users.findById(user.getId())).thenReturn(Optional.of(user));

        // Đăng nhập một lần để có refresh token thật, rồi giữ lại phiên mà service đã lưu.
        login = service.start(user);
        ArgumentCaptor<RefreshSession> saved = ArgumentCaptor.forClass(RefreshSession.class);
        verify(sessions).save(saved.capture());
        session = saved.getValue();
        when(sessions.lockById(sessionId())).thenReturn(Optional.of(session));
        clearInvocations(sessions);
    }

    @Test
    void path1_validToken_rotates() {
        // WB-23-01: trả token mới, giữ nguyên mốc 7 ngày, chỉ lưu giá trị băm.
        LoginResponse refreshed = service.refresh(login.refreshToken());
        assertNotEquals(login.refreshToken(), refreshed.refreshToken());
        assertEquals(login.refreshExpiresAt(), refreshed.refreshExpiresAt());
        assertEquals("jwt", refreshed.accessToken());
        verify(sessions).save(session);
        String storedHash = (String) ReflectionTestUtils.getField(session, "secretHash");
        assertNotNull(storedHash);
        assertFalse(refreshed.refreshToken().contains(storedHash));
        // Token cũ hỏng ngay sau khi đổi.
        assertRejected(login.refreshToken());
    }

    @Test
    void path2_wrongFormat_rejectedBeforeQuery() {
        // WB-23-02
        assertRejected("abc");
        verify(sessions, never()).lockById(any());
    }

    @Test
    void path3_invalidUuid_rejectedBeforeQuery() {
        // WB-23-03: đủ 36 ký tự hợp lệ nhưng không phải UUID.
        assertRejected("-".repeat(36) + login.refreshToken().substring(36));
        verify(sessions, never()).lockById(any());
    }

    @Test
    void path4_unknownSession_rejected() {
        // WB-23-04
        assertRejected(UUID.randomUUID() + login.refreshToken().substring(36));
    }

    @Test
    void path5_wrongSecret_rejected() {
        // WB-23-05: đúng mã phiên nhưng sai phần bí mật.
        assertRejected(sessionId() + "." + "A".repeat(43));
    }

    @Test
    void path6_expired_rejected() {
        // WB-23-06
        ReflectionTestUtils.setField(session, "expiresAt", Instant.now().minusSeconds(1));
        assertRejected(login.refreshToken());
    }

    @Test
    void path7_userMissing_rejected() {
        // WB-23-07
        when(users.findById(user.getId())).thenReturn(Optional.empty());
        assertRejected(login.refreshToken());
    }

    @Test
    void path8_userBlocked_rejected() {
        // WB-23-08
        user.changeStatus(UserStatus.BLOCKED);
        assertRejected(login.refreshToken());
    }

    @Test
    void path9_blockedThenUnblocked_stillRejected() {
        // WB-23-09: đã ACTIVE lại nhưng phiên bản token đã tăng, nên phiên cũ không sống lại.
        user.changeStatus(UserStatus.BLOCKED);
        user.changeStatus(UserStatus.ACTIVE);
        assertRejected(login.refreshToken());
    }

    @Test
    void logout1_validToken_deletesSession() {
        // WB-24-01
        service.logout(login.refreshToken());
        verify(sessions).delete(session);
    }

    @Test
    void logout2_wrongSecret_keepsSession() {
        // WB-24-02: người không có bí mật không đăng xuất hộ được phiên của người khác.
        service.logout(sessionId() + "." + "A".repeat(43));
        verify(sessions, never()).delete(any());
    }

    private UUID sessionId() {
        return UUID.fromString(login.refreshToken().substring(0, 36));
    }

    private void assertRejected(String token) {
        clearInvocations(sessions);
        var error = assertThrows(BadCredentialsException.class, () -> service.refresh(token));
        assertEquals(EXPIRED, error.getMessage());
        verify(sessions, never()).save(any());
    }
}
