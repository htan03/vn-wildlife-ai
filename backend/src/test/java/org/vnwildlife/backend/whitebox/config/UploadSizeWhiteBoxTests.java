package org.vnwildlife.backend.whitebox.config;

import org.vnwildlife.backend.config.UploadSizeExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Đường cơ sở của UploadSizeExceptionHandler.messageFor (WB-17).
// messageFor là hàm private nên được kiểm tra qua hàm tooLarge đang gọi nó.
class UploadSizeWhiteBoxTests {
    private final UploadSizeExceptionHandler handler = new UploadSizeExceptionHandler();

    @Test
    void path1_avatar_returnsE113() {
        assertMessage("/api/me/avatar", "Ảnh tối đa 5 MB, kể cả sau xử lý metadata");
    }

    @Test
    void path2_submission_returnsE306() {
        assertMessage("/api/submissions", "Ảnh tối đa 5 MB, toàn bộ request tối đa 6 MB");
    }

    @Test
    void path3_cover_returnsE508() {
        assertMessage("/api/admin/species/7341628a-51f3-4a18-8bc2-000000000014/cover-image",
                "Ảnh không được vượt quá 5 MB");
    }

    private void assertMessage(String path, String expected) {
        var problem = handler.tooLarge(new MaxUploadSizeExceededException(5_242_880),
                new MockHttpServletRequest("POST", path));
        assertEquals(413, problem.getStatus());
        assertEquals(expected, problem.getDetail());
    }
}
