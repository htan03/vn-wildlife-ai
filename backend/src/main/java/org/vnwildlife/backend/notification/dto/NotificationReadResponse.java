package org.vnwildlife.backend.notification.dto;

import java.util.UUID;

// Kết quả của PATCH /api/me/notifications/{id}/read (REQ-20).
// App cập nhật nhãn "Mới" và số trên chuông theo dữ liệu này, không tự trừ 1.
public record NotificationReadResponse(
        UUID id,
        boolean read,      // trạng thái đọc sau cập nhật
        long unreadCount   // số chưa đọc còn lại, đếm trên server
) {
}
