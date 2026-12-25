package org.vnwildlife.backend.dashboard.dto;

import java.util.List;

// Toàn bộ số liệu của trang Tổng quan (REQ-29)
public record DashboardResponse(
        long pendingCount,   // thẻ "Chờ kiểm duyệt"
        long approvedCount,  // thẻ "Đã xác nhận"
        long taxonCount,     // thẻ "Mục động vật"
        long userCount,      // thẻ "Người dùng"
        List<PendingSubmissionRow> pendingSubmissions // bảng "Những ghi nhận mới"
) {
}
