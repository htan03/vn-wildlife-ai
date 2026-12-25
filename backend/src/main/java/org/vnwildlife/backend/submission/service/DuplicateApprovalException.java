package org.vnwildlife.backend.submission.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

// E406 (409): cùng người gửi + cùng ảnh + cùng loài xác nhận đã có một đóng góp khác được duyệt.
// Có class riêng để trang admin phân biệt với E403 (cũng là 409) và điền sẵn lý do từ chối.
public class DuplicateApprovalException extends ResponseStatusException {
    // Lý do từ chối gợi ý cho admin (REQ-18)
    public static final String SUGGESTED_REASON = "Trùng ghi nhận cùng ảnh và loài";

    public DuplicateApprovalException() {
        super(HttpStatus.CONFLICT, "Ảnh này đã có ghi nhận được duyệt cho loài đã chọn");
    }
}
