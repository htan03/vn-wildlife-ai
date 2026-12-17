package org.vnwildlife.backend.notification.dto;

import org.springframework.data.domain.Page;
import java.util.List;

/**
 * DTO cho API GET /api/me/notifications: một trang thông báo + số chưa đọc.
 * Không trả thẳng Page của Spring vì JSON của nó rối và không ổn định.
 */
public record NotificationPageResponse(
        // Phần 1: các thành phần = các ô dữ liệu app cần (thành khóa JSON)
        List<NotificationResponse> content, // các thông báo của trang này ( lấy DTO, không phải entity)
        int number,                         // trang hiện tại, tính từ 0
        int size,                           // số mục mỗi trang
        long totalElements,                 // tổng số thông báo
        int totalPages,                     // tổng số trang, để app biết còn trang sau không
        long unreadCount                    // số chưa đọc, hiện trên chuông (Page không có, phải đếm riêng)
) {
    // Phần 2: hàm static from(Entity) để đổi Entity thành Response, đóng gói cả trang.
    // Service gọi: from(page.map(NotificationResponse::from), unreadCount)
    public static NotificationPageResponse from(Page<NotificationResponse> page, long unreadCount) {
        return new NotificationPageResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                unreadCount
        );
    }
}
