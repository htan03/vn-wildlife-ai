package org.vnwildlife.backend.submission.controller;

import jakarta.validation.Valid;
import org.springframework.core.io.Resource;
import org.vnwildlife.backend.media.ImageStore.StoredImage;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.submission.dto.*;
import org.vnwildlife.backend.submission.service.SubmissionService;
import java.util.UUID;

@RestController
public class SubmissionController {
    private final SubmissionService service;
    public SubmissionController(SubmissionService service) { this.service = service; }

    // Gửi một đóng góp mới vào hệ thống
    @PostMapping(value = "/api/submissions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<SubmissionResponse> create(@AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestPart("metadata") CreateSubmissionRequest metadata, @RequestPart("image") MultipartFile image) {
        var result = service.createWithResult(principal.getId(), metadata, image);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.submission());
    }

    // Xem danh sách đóng góp của tôi
    @GetMapping("/api/me/submissions")
    public SubmissionPageResponse<SubmissionResponse> list(@AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return SubmissionPageResponse.from(service.getMySubmissions(principal.getId(), paging(page, size)));
    }

    // Xem chi tiết một đóng góp của tôi
    @GetMapping("/api/me/submissions/{id}")
    public SubmissionResponse detail(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return service.getMySubmission(principal.getId(), id);
    }

    // Xem ảnh đóng góp của tôi
    @GetMapping("/api/me/submissions/{id}/image")
    public ResponseEntity<Resource> image(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id) {
        return imageResponse(service.getMyImage(principal.getId(), id));
    }

    // Dùng chung cho mọi danh sách đóng góp (app, API admin, trang web admin): kiểm tra page/size từ URL.
    // Không ghi public/private (phạm vi package) nên chỉ các controller cùng package (AdminSubmissionController,
    // SubmissionPageController) gọi lại được. Sắp xếp do service quyết định, không lấy từ URL.
    static PageRequest paging(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST, "page phải >= 0, size từ 1 đến 100");
        }
        return PageRequest.of(page, size);
    }

    // Trả ảnh với header an toàn: không cho trình duyệt/proxy lưu cache (ảnh riêng tư),
    // nosniff để trình duyệt không đoán sai kiểu file.
    static ResponseEntity<Resource> imageResponse(StoredImage image) {
        return ResponseEntity.ok().contentType(image.contentType())
                .header(HttpHeaders.CACHE_CONTROL, "private, no-store")
                .header("X-Content-Type-Options", "nosniff").body(image.content());
    }
}
