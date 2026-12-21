package org.vnwildlife.backend.submission.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.submission.dto.*;
import org.vnwildlife.backend.submission.service.SubmissionService;
import java.util.UUID;

// API JSON cho admin (cùng dữ liệu với trang web, dùng khi gọi bằng Postman/ứng dụng khác).
// Thuộc chain session của SecurityConfig: cần đăng nhập ADMIN, POST cần CSRF.
@RestController
@RequestMapping("/api/admin/submissions")
public class AdminSubmissionController {
    private final SubmissionService service;
    public AdminSubmissionController(SubmissionService service) { this.service = service; }

    // Hàng chờ duyệt, phân trang (page >= 0, size 1-100).
    @GetMapping("/pending")
    public SubmissionPageResponse<AdminSubmissionResponse> pending(@AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return SubmissionPageResponse.from(service.getPendingAdminSubmissions(principal.getId(), SubmissionController.paging(page, size)));
    }

    // Chi tiết một đóng góp kèm vị trí GPS và thông tin quyết định.
    @GetMapping("/{id}")
    public AdminSubmissionResponse detail(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return service.getAdminSubmission(principal.getId(), id);
    }

    // Ảnh gốc của đóng góp.
    @GetMapping("/{id}/image")
    public ResponseEntity<Resource> image(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return SubmissionController.imageResponse(service.getAdminImage(principal.getId(), id));
    }
}
