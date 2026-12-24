package org.vnwildlife.backend.diary.controller;

import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

// Đổi lỗi của DiaryController thành JSON ProblemDetail
@RestControllerAdvice(assignableTypes = DiaryController.class)
public class DiaryExceptionHandler {

    // 404 (E405) và 400 do ta tự ném
    @ExceptionHandler(ResponseStatusException.class)
    public ProblemDetail status(ResponseStatusException exception) {
        return ProblemDetail.forStatusAndDetail(exception.getStatusCode(), exception.getReason());
    }

    // id không phải UUID, page/size không phải số
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail badParameter(MethodArgumentTypeMismatchException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "Tham số không hợp lệ: id phải là UUID, page và size phải là số nguyên");
    }

    // Lỗi ngoài dự kiến: ghi log chi tiết, chỉ trả câu chung cho app
    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception exception) {
        LoggerFactory.getLogger(getClass()).error("Không xử lý được yêu cầu nhật ký", exception);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Không xử lý được nhật ký, vui lòng thử lại sau");
    }
}