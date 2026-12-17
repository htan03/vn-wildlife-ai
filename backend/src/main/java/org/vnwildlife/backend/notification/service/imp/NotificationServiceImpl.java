package org.vnwildlife.backend.notification.service.imp;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.notification.dto.NotificationPageResponse;
import org.vnwildlife.backend.notification.dto.NotificationResponse;
import org.vnwildlife.backend.notification.dto.UnreadCountResponse;
import org.vnwildlife.backend.notification.entity.Notification;
import org.vnwildlife.backend.notification.enums.NotificationType;
import org.vnwildlife.backend.notification.repository.NotificationRepository;
import org.vnwildlife.backend.notification.service.NotificationService;
import org.springframework.transaction.annotation.Transactional;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.UUID;

@Service
public class NotificationServiceImpl implements NotificationService {
    private final NotificationRepository notificationRepository;

    public NotificationServiceImpl(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }


    // (1) Hàm gọi: approve()/reject() trong SubmissionServiceImpl. Bắt buộc có transaction sẵn.
    @Override
    @Transactional(propagation = Propagation.MANDATORY) // ném lỗi ngay nếu hàm gọi chưa có transaction.
    public void createForDecision(Submission submission) {
        // Việc 1: đã có thông báo thì dừng.
        if (notificationRepository.existsBySubmission_Id(submission.getId())){
            return;
        }
        // Việc 2: suy ra loại thông báo từ trạng thái đóng góp.
        NotificationType notificationType;
        if(submission.getStatus() == SubmissionStatus.APPROVED){
            notificationType = NotificationType.APPROVED;
        } else if (submission.getStatus() == SubmissionStatus.REJECTED) {
            notificationType = NotificationType.REJECTED;
        } else {
            throw new IllegalStateException(
                    "Chỉ tạo thông báo cho đóng góp đã duyệt hoặc bị từ chối, trạng thái hiện tại: "
                            + submission.getStatus());
        }

        // Việc 3: tạo thông báo và lưu vào DB.

        // Tạo thông báo không cần truyền user, người nhận là người gửi đóng góp.
        // Object thông báo mới tạo chưa có id, createdAt, chưa có trong DB.
        Notification notification = new Notification(submission, notificationType);
        // lưu vào DB; INSERT chạy khi transaction duyệt commit.
        notificationRepository.save(notification);
    }

    // (2) Hàm gọi: controller, GET /api/me/notifications. Chỉ đọc.
    @Override
    @Transactional(readOnly = true)
    public NotificationPageResponse listMine(UUID authenticatedUserId, Pageable pageable) {
        // Lấy 1 trang thông báo entity từ DB (đã JOIN sẵn đóng góp và loài).
        Page<Notification> page = notificationRepository.findByUser_Id(authenticatedUserId, pageable);
        // Lấy cả trang entity (đã có dữ liệu từ DB) và đổi sang DTO. Map lần lượt từng phần tử --> trả về trang mới
        Page<NotificationResponse> dtoPage = page.map(NotificationResponse::from);
        // Đếm số thông báo chưa đọc.
        long unread = notificationRepository.countByUser_IdAndReadAtIsNull(authenticatedUserId);
        // Đóng hộp cả trang: from gói trang mới và số unread thành 1 object. Cho Controller nhận object này và gửi ra JSON.
        return NotificationPageResponse.from(dtoPage, unread);
    }

    // (3) Hàm gọi: controller, GET /unread-count. Chỉ đọc.
    @Override
    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(UUID authenticatedUserId) {
        // Đếm số thông báo chưa đọc.
        long count = notificationRepository.countByUser_IdAndReadAtIsNull(authenticatedUserId);
        // Bọc số đó vào DTO bằng constructor do record tự sinh.
        return new UnreadCountResponse(count);
    }

    // (4) Hàm gọi: controller, GET /{id}. CÓ GHI (read_at), không được readOnly.
    @Override
    @Transactional
    public NotificationResponse openMine(UUID authenticatedUserId, UUID notificationId) {
        // Tìm thông báo, không có trả về 404
        Notification notification = notificationRepository
                .findByIdAndUser_Id(notificationId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không tìm thấy thông báo"
                ));

        // Đánh dấu đã đọc.
        notification.markRead();

        // Trả về DTO.
        return NotificationResponse.from(notification);
    }
}
