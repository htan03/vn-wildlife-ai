package org.vnwildlife.backend.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

// Báo lỗi khi file gửi lên vượt giới hạn trong application.properties (E113, E306, E508).
// Spring đọc file TRƯỚC khi chọn controller, nên handler gắn với controller cụ thể (assignableTypes)
// không được gọi. Vì vậy class này không khai báo assignableTypes, để áp dụng cho mọi đường dẫn.
@RestControllerAdvice
public class UploadSizeExceptionHandler {

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ProblemDetail tooLarge(MaxUploadSizeExceededException exception, HttpServletRequest request) {
        // Trang web admin không đọc JSON: ném lại để Spring trả trang lỗi 413 như cũ.
        if (!request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
            throw exception;
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.PAYLOAD_TOO_LARGE,
                "Ảnh tối đa 5 MB, toàn bộ lần gửi tối đa 6 MB");
    }
}
