package org.vnwildlife.backend.whitebox.submission;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.*;

// Đường cơ sở của SubmissionServiceImpl.activeUser (WB-18): hàm kiểm tra người gọi trước mọi thao tác.
// activeUser là hàm private nên gọi qua reflection, không đổi code nghiệp vụ để phục vụ test.
class SubmissionAccessWhiteBoxTests extends SubmissionTestSupport {

    @Test
    void path1_admin_returnsUser() {
        // WB-18-01: chức năng quản trị, người gọi là ADMIN đang hoạt động.
        assertSame(admin, activeUser(ADMIN_ID, true));
    }

    @Test
    void path2_nullId_unauthorized() {
        // WB-18-02: không có mã người dùng -> 401, không truy vấn database.
        assertError(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập", () -> activeUser(null, true));
        verifyNoInteractions(users);
    }

    @Test
    void path3_missingUser_unauthorized() {
        // WB-18-03: tài khoản đã bị xóa.
        UUID deleted = UUID.fromString("99999999-1234-4234-8234-123456789012");
        when(users.findById(deleted)).thenReturn(Optional.empty());
        assertError(HttpStatus.UNAUTHORIZED, "Tài khoản không còn tồn tại", () -> activeUser(deleted, true));
    }

    @Test
    void path4_blocked_forbidden() {
        // WB-18-04: tài khoản đang bị khóa.
        admin.changeStatus(UserStatus.BLOCKED);
        assertError(HttpStatus.FORBIDDEN, "Tài khoản không còn hoạt động", () -> activeUser(ADMIN_ID, true));
    }

    @Test
    void path5_userAsAdmin_forbidden() {
        // WB-18-05: người dùng thường gọi chức năng quản trị.
        assertError(HttpStatus.FORBIDDEN, "Chỉ quản trị viên được truy cập", () -> activeUser(SENDER_ID, true));
    }

    @Test
    void path6_user_returnsUser() {
        // WB-18-06: người dùng thường gọi chức năng của chính mình.
        assertSame(sender, activeUser(SENDER_ID, false));
    }

    private User activeUser(UUID id, boolean administrator) {
        return ReflectionTestUtils.invokeMethod(service, "activeUser", id, administrator);
    }
}
