package org.vnwildlife.backend.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

// Trả nội dung lỗi cho API đăng ký. Không có class này thì phản hồi chỉ có mã lỗi, không có lý do.
@RestControllerAdvice(assignableTypes = AccountController.class)
public class AccountExceptionHandler {
    // E106 (409): email đã được sử dụng. Giữ nguyên mã lỗi và câu thông báo nơi ném lỗi đã đặt.
    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail conflict(ResponseStatusException exception) {
        return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
    }

    // E107 (400): dữ liệu sai, kèm danh sách ô sai để người dùng biết cần sửa ô nào.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail validation(MethodArgumentNotValidException exception) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Dữ liệu đăng ký không hợp lệ");
        problem.setProperty("errors", exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage()).toList());
        return problem;
    }

    // E108 (400): JSON hỏng hoặc có trường không được phép, ví dụ tự gửi role hay status.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail malformed(HttpMessageNotReadableException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "JSON không hợp lệ hoặc có trường không được phép; chỉ được gửi displayName, email và password");
    }
}
