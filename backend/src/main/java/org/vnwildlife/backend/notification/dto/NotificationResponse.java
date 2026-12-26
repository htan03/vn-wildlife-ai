package org.vnwildlife.backend.notification.dto;

import org.vnwildlife.backend.notification.enums.NotificationType;

import java.time.Instant;
import java.util.UUID;
import org.vnwildlife.backend.notification.entity.Notification;
import org.vnwildlife.backend.submission.entity.Submission;

/**
 * DTO: một thông báo gửi cho app Flutter (REQ-20).
 * Không trả thẳng entity Notification: tránh lộ user, lỗi LAZY, vòng lặp JSON.
 */
public record NotificationResponse(
        // Phần 1: các thành phần = các ô dữ liệu app cần (thành khóa JSON)
        UUID id,                     // app gọi GET /api/me/notifications/{id}
        NotificationType type,       // APPROVED hiện nút "Mở nhật ký"; REJECTED hiện nút "Xem đóng góp"
        boolean read,                // đổi từ readAt != null; app chỉ cần biết chưa đọc thì in đậm nếu
        Instant createdAt,           // giờ
        UUID submissionId,           // nút mở chi tiết đóng góp (REJECTED)
        UUID diaryEntryId,           // nút mở mục nhật ký, app gọi GET /api/me/diary/{id}; chỉ có khi APPROVED, còn lại null
        String message,              // câu ghép sẵn ví dụ "Quản trị viên xác nhận loài: Rắn lục đuôi đỏ." hoặc "Lý do: Ảnh quá mờ…".
        String confirmedSpeciesName, // chỉ có khi APPROVED, còn lại null
        String rejectionReason       // chỉ có khi REJECTED, còn lại null
) {
    // Phần 2: hàm static from(Entity) để đổi Entity thành Response
    // from(...): đổi entity thành DTO, gọi TRONG transaction của service, bỏ dữ liệu vào khuôn
    // diaryEntryId do service tìm và truyền vào, vì Notification không có quan hệ trực tiếp với nhật ký
    public static NotificationResponse from(Notification n, UUID diaryEntryId) {
        // Việc 1: lấy đóng góp
        Submission s = n.getSubmission();

        // Việc 2: chuẩn bị biến và ghép câu theo loại
        String speciesName = null;
        String reason = null;
        String message;
        if (n.getType() == NotificationType.APPROVED){
            speciesName = s.getConfirmedSpecies().getDisplayName();
            message = "Quản trị viên xác nhận loài: " + speciesName + ".";
        } else {
            reason = s.getRejectionReason();
            message = "Lý do: " + reason;
        }

        //Việc 3: đóng hộp, thứ tự tham số khớp với thứ tự khái báo ở phần 1
        return new NotificationResponse( // gọi constructor do record tự sinh
                n.getId(),
                n.getType(),
                n.isRead(),
                n.getCreatedAt(),
                s.getId(),
                diaryEntryId,
                message,
                speciesName,
                reason
        );
    }
}
