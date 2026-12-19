package org.vnwildlife.backend.notification.controller;

import ch.qos.logback.classic.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;


// Class này handler thông báo lỗi theo chuẩn ProblemDetail cho NotificationController và return JSON.
@RestControllerAdvice(assignableTypes = NotificationController.class) // assignableTypes giới hạn phạm vị chỉ cho controller thông báo.
public class NotificationExceptionHandler {

    // Bắt lỗi ResponseStatusException (lỗi 404 và 400)
    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail status(ResponseStatusException exception) {
        // tạo một ProblemDetail với status và detail, còn title, type, instance Spring tự điền.
        return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
    }

    // Bắt MethodArgumentTypeMismatchException (id hoặc số sai định dạng)
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail badParameter(MethodArgumentTypeMismatchException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Tham số không hợp lệ: id phải là UUID, page và size phải là số nguyên");
    }

    // Bắt mọi lỗi còn lại (Exception), trả 500.
    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception exception) {
        org.slf4j.LoggerFactory.getLogger(getClass()).error("Không xử lý được yêu cầu thông báo", exception);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Không xử lý được thông báo, vui lòng thử lại sau");
    }
}
