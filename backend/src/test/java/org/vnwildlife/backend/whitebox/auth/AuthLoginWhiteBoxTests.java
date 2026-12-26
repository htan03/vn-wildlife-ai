package org.vnwildlife.backend.whitebox.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.vnwildlife.backend.auth.dto.LoginRequest;
import org.vnwildlife.backend.auth.dto.LoginResponse;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.auth.service.RefreshSessionRepository;
import org.vnwildlife.backend.auth.service.RefreshSessionService;
import org.vnwildlife.backend.auth.service.imp.AuthServiceImpl;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Mỗi test tương ứng một đường cơ bản khả thi của AuthServiceImpl.login (Bảng 5.3).
// Repository, bộ mã hóa mật khẩu và dịch vụ cấp token được giả lập; không dùng database.
@ExtendWith(MockitoExtension.class)
class AuthLoginWhiteBoxTests {
    @Mock UserRepository users;
    @Mock PasswordEncoder encoder;
    @Mock JwtTokenService tokens;
    AuthServiceImpl service;
    User user01;

    @BeforeEach
    void setUp() {
        // Constructor tạo mã băm giả bằng encode(); cố định giá trị để kiểm tra nhánh 2T.
        when(encoder.encode(anyString())).thenReturn("$dummy");
        service = new AuthServiceImpl(users, encoder, new RefreshSessionService(mock(RefreshSessionRepository.class), users, tokens));
        user01 = new User("user01@vnwildlife.test", "$hash", "An");
    }

    @Test
    void path1_validCredentials() {
        // WB-B-01: pilot 1-2F-4-5-6F-7F-8F-10-11, email tồn tại, đúng mật khẩu, ACTIVE.
        when(users.findByEmailIgnoreCase("user01@vnwildlife.test")).thenReturn(Optional.of(user01));
        when(encoder.matches("Test@1234", "$hash")).thenReturn(true);
        when(tokens.issue(any(), anyInt())).thenReturn(
                new JwtTokenService.IssuedToken("a.b.c", Instant.now().plusSeconds(900), 900));

        LoginResponse res = service.login(new LoginRequest("user01@vnwildlife.test", "Test@1234"));

        assertEquals("a.b.c", res.accessToken());
        assertEquals("Bearer", res.tokenType());
        assertEquals(900, res.expiresIn());
    }

    @Test
    void path2_unknownEmail() {
        // WB-B-02: lật nút 2, đường 1-2T-3-5-6T-9-11, email không tồn tại.
        when(users.findByEmailIgnoreCase("unknown@vnwildlife.test")).thenReturn(Optional.empty());

        assertThrows(BadCredentialsException.class,
                () -> service.login(new LoginRequest("unknown@vnwildlife.test", "Test@1234")));
        // Nhánh 2T: vẫn so khớp với mã băm giả để thời gian phản hồi tương đương (NFR-02).
        verify(encoder).matches("Test@1234", "$dummy");
        verify(tokens, never()).issue(any(), anyInt());
    }

    @Test
    void path3_wrongPassword() {
        // WB-B-03: lật nút 7, đường 1-2F-4-5-6F-7T-9-11, email tồn tại nhưng sai mật khẩu.
        when(users.findByEmailIgnoreCase("user01@vnwildlife.test")).thenReturn(Optional.of(user01));
        when(encoder.matches("SaiMatKhau1", "$hash")).thenReturn(false);

        assertThrows(BadCredentialsException.class,
                () -> service.login(new LoginRequest("user01@vnwildlife.test", "SaiMatKhau1")));
        verify(tokens, never()).issue(any(), anyInt());
    }

    @Test
    void path4_blockedAccount() {
        // WB-B-04: lật nút 8, đường 1-2F-4-5-6F-7F-8T-9-11, đúng mật khẩu nhưng BLOCKED.
        // SRS v1.3 (E117): báo riêng là bị khóa, không dùng chung lỗi sai mật khẩu như trước.
        user01.changeStatus(UserStatus.BLOCKED);
        when(users.findByEmailIgnoreCase("user01@vnwildlife.test")).thenReturn(Optional.of(user01));
        when(encoder.matches("Test@1234", "$hash")).thenReturn(true);

        assertThrows(LockedException.class,
                () -> service.login(new LoginRequest("user01@vnwildlife.test", "Test@1234")));
        verify(tokens, never()).issue(any(), anyInt());
    }
}
