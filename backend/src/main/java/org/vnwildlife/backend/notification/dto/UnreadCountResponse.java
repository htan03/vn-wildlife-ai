package org.vnwildlife.backend.notification.dto;


/**
 * DTO cho API GET /api/me/notifications/unread-count: chỉ trả 1 số trên chuông.
 * Bọc trong object để JSON tự mô tả ({"unreadCount": 3}) và sau này thêm trường được.
 */
public record UnreadCountResponse(
        long unreadCount // số thật (vd 150)
) {
    //không cần hàm from, vì service sẽ gọi thẳng new UnreadCountResponse(soDem)
}

// Java tự sinh sẵn accessor:  public long unreadCount() { return unreadCount; }
// Đọc: response.unreadCount()
