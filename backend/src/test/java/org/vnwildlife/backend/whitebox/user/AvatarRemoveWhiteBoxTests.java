package org.vnwildlife.backend.whitebox.user;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.AvatarImageStorage;
import org.vnwildlife.backend.user.service.UserAvatarService;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của UserAvatarService.remove (WB-14).
class AvatarRemoveWhiteBoxTests {
    private static final UUID USER_ID = UUID.fromString("bbbbbbbb-1234-4234-8234-123456789012");
    private static final String OLD_KEY = "anh-cu.jpg";
    private UserRepository users;
    private AvatarImageStorage images;
    private UserAvatarService service;
    private User user;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        images = mock(AvatarImageStorage.class);
        service = new UserAvatarService(users, images);
        user = new User("user01@vnwildlife.test", "$hash", "An");
        user.changeAvatar(OLD_KEY);
        when(users.findByIdForAvatarUpdate(USER_ID)).thenReturn(Optional.of(user));
        when(users.saveAndFlush(user)).thenReturn(user);
        // Không có Spring nên tự mở danh sách "việc làm sau khi commit" mà hàm remove cần.
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void path1_hasAvatar_removes() {
        // WB-14-01: xóa khóa ảnh trong database trước, chỉ xóa tệp sau khi commit.
        assertNull(service.remove(USER_ID).avatarUrl());
        assertNull(user.getAvatarImageKey());
        verify(users).saveAndFlush(user);
        verify(images, never()).delete(any());

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        verify(images).delete(OLD_KEY);
    }

    @Test
    void path2_missingUser_throws() {
        // WB-14-02
        when(users.findByIdForAvatarUpdate(USER_ID)).thenReturn(Optional.empty());
        assertRejected(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng");
    }

    @Test
    void path3_blocked_throws() {
        // WB-14-03: tài khoản bị khóa không được đổi ảnh.
        user.changeStatus(UserStatus.BLOCKED);
        assertRejected(HttpStatus.FORBIDDEN, "Tài khoản không còn hoạt động");
        assertEquals(OLD_KEY, user.getAvatarImageKey());
    }

    @Test
    void path4_noAvatar_doesNothing() {
        // WB-14-04: chưa có ảnh -> không báo lỗi, không ghi gì.
        user.changeAvatar(null);
        assertNull(service.remove(USER_ID).avatarUrl());
        assertNothingChanged();
    }

    private void assertRejected(HttpStatus status, String reason) {
        var error = assertThrows(ResponseStatusException.class, () -> service.remove(USER_ID));
        assertEquals(status, error.getStatusCode());
        assertEquals(reason, error.getReason());
        assertNothingChanged();
    }

    private void assertNothingChanged() {
        verify(users, never()).saveAndFlush(any());
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        verifyNoInteractions(images);
    }
}
