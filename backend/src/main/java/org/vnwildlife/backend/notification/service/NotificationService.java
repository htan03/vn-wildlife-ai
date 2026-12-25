package org.vnwildlife.backend.notification.service;

import org.springframework.data.domain.Pageable;
import org.vnwildlife.backend.notification.dto.NotificationPageResponse;
import org.vnwildlife.backend.notification.dto.NotificationReadResponse;
import org.vnwildlife.backend.notification.dto.NotificationResponse;
import org.vnwildlife.backend.notification.dto.UnreadCountResponse;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.UUID;

public interface NotificationService {

    // Tạo 1 thông báo khi admin duyệt/từ chối; đã có rồi thì bỏ qua.
    // Gọi trong transaction duyệt(đạt 3 yêu cầu cùng lúc: đã tải đóng góp, đã đổi trạng thái, đã tạo thông báo thành công).
    // Chỉ hàm này nhận entity, trong service imp hàm này có sẵn entity vừa đổi trạng thái trong cùng transaction.
    void createForDecision(Submission submission);

    // Lấy danh sách thông báo của tôi (theo user đang đăng nhập) (có phân trang + số chưa đọc).
    // authenticatedUserId lấy từ JWT, chống lộ userId, chống IDOR.
    // Trả về dữ liệu DTO để xong luôn bên trong service.
    NotificationPageResponse listMine(UUID authenticatedUserId, Pageable pageable);

    // Đếm số thông báo chưa đọc (hiện trên chuông).
    UnreadCountResponse unreadCount(UUID authenticatedUserId);

    // Mở chi tiết, CHỈ ĐỌC: không làm thay đổi số chưa đọc.
    // Không có hoặc không phải của tôi -> 404.
    NotificationResponse openMine(UUID authenticatedUserId, UUID notificationId);

    // Đánh dấu đã đọc, app gọi sau khi mở chi tiết thành công. Gọi lại nhiều lần kết quả vẫn như một lần.
    // Không có hoặc không phải của tôi -> 404.
    NotificationReadResponse markRead(UUID authenticatedUserId, UUID notificationId);

}
