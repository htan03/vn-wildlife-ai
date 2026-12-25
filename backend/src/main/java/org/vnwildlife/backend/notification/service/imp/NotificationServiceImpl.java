package org.vnwildlife.backend.notification.service.imp;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.diary.repository.DiaryEntryRepository;
import org.vnwildlife.backend.notification.dto.NotificationPageResponse;
import org.vnwildlife.backend.notification.dto.NotificationReadResponse;
import org.vnwildlife.backend.notification.dto.NotificationResponse;
import org.vnwildlife.backend.notification.dto.UnreadCountResponse;
import org.vnwildlife.backend.notification.entity.Notification;
import org.vnwildlife.backend.notification.enums.NotificationType;
import org.vnwildlife.backend.notification.repository.NotificationRepository;
import org.vnwildlife.backend.notification.service.NotificationService;
import org.springframework.transaction.annotation.Transactional;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class NotificationServiceImpl implements NotificationService {
    private final NotificationRepository notificationRepository;
    private final DiaryEntryRepository diaryEntryRepository;

    public NotificationServiceImpl(NotificationRepository notificationRepository,
                                   DiaryEntryRepository diaryEntryRepository) {
        this.notificationRepository = notificationRepository;
        this.diaryEntryRepository = diaryEntryRepository;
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
        // Tìm mã nhật ký của cả trang bằng 1 câu truy vấn (tránh N+1).
        Map<UUID, UUID> diaryIds = diaryIdsOf(page.getContent());
        // Lấy cả trang entity (đã có dữ liệu từ DB) và đổi sang DTO. Map lần lượt từng phần tử --> trả về trang mới
        Page<NotificationResponse> dtoPage = page.map(notification ->
                NotificationResponse.from(notification, diaryIds.get(notification.getSubmission().getId())));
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

    // (4) Hàm gọi: controller, GET /{id}. Chỉ đọc, KHÔNG đánh dấu đã đọc (REQ-20).
    @Override
    @Transactional(readOnly = true)
    public NotificationResponse openMine(UUID authenticatedUserId, UUID notificationId) {
        Notification notification = findMine(authenticatedUserId, notificationId);
        Map<UUID, UUID> diaryIds = diaryIdsOf(List.of(notification));
        // Trả về DTO.
        return NotificationResponse.from(notification, diaryIds.get(notification.getSubmission().getId()));
    }

    // (5) Hàm gọi: controller, PATCH /{id}/read. CÓ GHI (read_at), không được readOnly.
    @Override
    @Transactional
    public NotificationReadResponse markRead(UUID authenticatedUserId, UUID notificationId) {
        Notification notification = findMine(authenticatedUserId, notificationId);
        // Đã đọc rồi thì markRead() không làm gì, nên gọi lại nhiều lần vẫn an toàn (idempotent).
        notification.markRead();
        // Hibernate tự ghi read_at xuống DB trước khi chạy câu đếm, nên số này đã trừ thông báo vừa đọc.
        long unread = notificationRepository.countByUser_IdAndReadAtIsNull(authenticatedUserId);
        return new NotificationReadResponse(notification.getId(), notification.isRead(), unread);
    }

    // Hàm phụ: tìm thông báo của tôi; không có hoặc của người khác đều trả về 404 (E404).
    private Notification findMine(UUID authenticatedUserId, UUID notificationId) {
        return notificationRepository
                .findByIdAndUser_Id(notificationId, authenticatedUserId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không tìm thấy thông báo"
                ));
    }

    // Hàm phụ: bảng tra mã đóng góp -> mã mục nhật ký. Đóng góp bị từ chối không có trong bảng, get() trả về null.
    private Map<UUID, UUID> diaryIdsOf(List<Notification> notifications) {
        List<UUID> submissionIds = notifications.stream()
                .map(notification -> notification.getSubmission().getId())
                .toList();
        return diaryEntryRepository.findBySubmission_IdIn(submissionIds).stream()
                .collect(Collectors.toMap(entry -> entry.getSubmission().getId(), entry -> entry.getId()));
    }
}
