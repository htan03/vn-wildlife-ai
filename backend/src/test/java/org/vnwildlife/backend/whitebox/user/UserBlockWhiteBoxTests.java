package org.vnwildlife.backend.whitebox.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.imp.UserServiceImpl;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của UserServiceImpl.block (WB-19).
class UserBlockWhiteBoxTests {
    private static final UUID USER_ID = UUID.fromString("bbbbbbbb-1234-4234-8234-123456789012");
    private static final UUID ADMIN_ID = UUID.fromString("aaaaaaaa-1234-4234-8234-123456789012");
    private final User user = new User("user01@vnwildlife.test", "$hash", "An");
    private UserRepository users;
    private UserServiceImpl service;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        service = new UserServiceImpl(users, mock(PasswordEncoder.class));
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
        when(users.saveAndFlush(user)).thenReturn(user);
    }

    @Test
    void path1_otherUser_blocks() {
        // WB-19-01: admin khóa người khác.
        assertEquals(UserStatus.BLOCKED, service.block(USER_ID, ADMIN_ID).status());
        verify(users).saveAndFlush(user);
    }

    @Test
    void path2_missingUser_throws() {
        // WB-19-02: E503.
        when(users.findById(USER_ID)).thenReturn(Optional.empty());
        assertRejected(ADMIN_ID, HttpStatus.NOT_FOUND, "Không tìm thấy người dùng");
    }

    @Test
    void path3_self_throws() {
        // WB-19-03: E505, tự khóa chính mình.
        assertRejected(USER_ID, HttpStatus.BAD_REQUEST, "Không thể tự khóa tài khoản đang đăng nhập");
        assertEquals(UserStatus.ACTIVE, user.getStatus());
    }

    private void assertRejected(UUID currentUserId, HttpStatus status, String reason) {
        var error = assertThrows(ResponseStatusException.class, () -> service.block(USER_ID, currentUserId));
        assertEquals(status, error.getStatusCode());
        assertEquals(reason, error.getReason());
        verify(users, never()).saveAndFlush(any());
    }
}
