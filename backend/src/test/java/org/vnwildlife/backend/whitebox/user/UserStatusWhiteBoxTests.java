package org.vnwildlife.backend.whitebox.user;

import org.junit.jupiter.api.Test;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Đường cơ sở của User.changeStatus (WB-13). tokenVersion tăng nghĩa là mọi token cũ bị thu hồi.
class UserStatusWhiteBoxTests {
    private final User user = new User("user01@vnwildlife.test", "$hash", "An");

    @Test
    void path1_block_incrementsVersion() {
        // WB-13-01: ACTIVE -> BLOCKED.
        user.changeStatus(UserStatus.BLOCKED);
        assertState(UserStatus.BLOCKED, 1);
    }

    @Test
    void path2_unblock_keepsVersion() {
        // WB-13-02: BLOCKED -> ACTIVE, không giảm lại nên token cũ không dùng lại được.
        user.changeStatus(UserStatus.BLOCKED);
        user.changeStatus(UserStatus.ACTIVE);
        assertState(UserStatus.ACTIVE, 1);
    }

    @Test
    void path3_blockAgain_keepsVersion() {
        // WB-13-03: BLOCKED -> BLOCKED, không tăng lần hai.
        user.changeStatus(UserStatus.BLOCKED);
        user.changeStatus(UserStatus.BLOCKED);
        assertState(UserStatus.BLOCKED, 1);
    }

    private void assertState(UserStatus status, int version) {
        assertEquals(status, user.getStatus());
        assertEquals(version, user.getTokenVersion());
    }
}
