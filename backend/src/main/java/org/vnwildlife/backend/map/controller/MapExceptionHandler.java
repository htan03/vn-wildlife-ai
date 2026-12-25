package org.vnwildlife.backend.map.controller;

import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

// Đổi lỗi của hai controller bản đồ thành JSON ProblemDetail
@RestControllerAdvice(assignableTypes = {AdminMapController.class, MapController.class})
public class MapExceptionHandler {

    // speciesId không phải UUID
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail badParameter(MethodArgumentTypeMismatchException exception) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "speciesId phải là UUID");
    }

    // Lỗi ngoài dự kiến: ghi log chi tiết, chỉ trả câu chung ra ngoài
    @ExceptionHandler(Exception.class)
    public ProblemDetail unexpected(Exception exception) {
        LoggerFactory.getLogger(getClass()).error("Không xử lý được yêu cầu bản đồ", exception);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR,
                "Không tải được dữ liệu bản đồ, vui lòng thử lại sau");
    }
}
