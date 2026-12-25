package org.vnwildlife.backend.notification.controller;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.notification.dto.NotificationPageResponse;
import org.vnwildlife.backend.notification.dto.NotificationReadResponse;
import org.vnwildlife.backend.notification.dto.NotificationResponse;
import org.vnwildlife.backend.notification.dto.UnreadCountResponse;
import org.vnwildlife.backend.notification.service.NotificationService;
import org.vnwildlife.backend.notification.dto.NotificationPageResponse;

import java.util.UUID;


@RestController
@RequestMapping("/api/me/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    // Constructor đùng để tạo 1 object service.
    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    // Hàm 1: danh sách thông báo, GET /api/me/notifications
    @GetMapping
    public NotificationPageResponse list(@AuthenticationPrincipal UserPrincipal principal, //stateless
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size) {
        return notificationService.listMine(principal.getId(), paging(page, size));
    }

    // Hàm 2: unreadCount, GET /api/me/notifications/unread-count
    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal UserPrincipal principal) {
        return notificationService.unreadCount(principal.getId());
    }

    // Hàm 3: open, GET /api/me/notifications/{id}. Chỉ xem, không đổi số chưa đọc.
    @GetMapping("/{id}")
    public NotificationResponse open(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable UUID id) {
        return notificationService.openMine(principal.getId(), id); // truyền đúng tham số từ service
    }

    // Hàm 4: markRead, PATCH /api/me/notifications/{id}/read. App gọi sau khi Hàm 3 thành công.
    // PATCH vì chỉ sửa một phần (trạng thái đọc) của thông báo đã có.
    @PatchMapping("/{id}/read")
    public NotificationReadResponse markRead(@AuthenticationPrincipal UserPrincipal principal,
                                             @PathVariable UUID id) {
        return notificationService.markRead(principal.getId(), id);
    }

    // Hàm phụ paging: kiểm tra tham số và sắp xếp
    private static PageRequest paging(int page, int size) {
        if(page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page phải >= 0, size từ 1 đến 100");
        }
        // Sắp xếp giảm dần theo time tạo, nếu trùng time thì sắp xếp theo id.
        Sort newestFirst  = Sort.by(Sort.Direction.DESC, "createdAt")
                // Spring lấy phần đã bắt được, tự đổi chuỗi sang UUID, rồi truyền vào tham số.
                // Tên tham số id phải trùng với tên trong {id}.
                .and(Sort.by(Sort.Direction.DESC, "id"));
        return PageRequest.of(page, size, newestFirst);
    }

}
