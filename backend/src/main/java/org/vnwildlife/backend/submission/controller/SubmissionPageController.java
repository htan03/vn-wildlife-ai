package org.vnwildlife.backend.submission.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.service.DuplicateApprovalException;
import org.vnwildlife.backend.submission.service.SubmissionService;
import java.util.UUID;

// @Controller (không có Rest): hàm trả về TÊN TEMPLATE Thymeleaf hoặc "redirect:...", không trả JSON.
// Toàn bộ /admin/** đã được SecurityConfig giới hạn cho ADMIN (session + CSRF).
@Controller
@RequestMapping("/admin/submissions")
public class SubmissionPageController {
    private final SubmissionService service;
    public SubmissionPageController(SubmissionService service) { this.service = service; }

    // @ModelAttribute: chạy TRƯỚC mọi hàm của controller này, bỏ sẵn dữ liệu dùng chung vào Model
    // (email hiện trên thanh trên cùng, tiêu đề trang) để không phải lặp lại ở từng hàm.
    @ModelAttribute
    public void common(Model model, @AuthenticationPrincipal UserPrincipal principal) {
        model.addAttribute("email", principal.getUsername());
        model.addAttribute("pageTitle", "Đóng góp");
    }

    // Danh sách đóng góp theo tab trạng thái: /admin/submissions?status=APPROVED&page=0&size=20.
    // Không truyền status -> tab "Chờ xem xét" (giữ nguyên hành vi cũ, các nút "Về hàng chờ" vẫn đúng).
    // status sai (ví dụ ?status=abc) -> Spring không đổi được sang enum -> 400.
    @GetMapping
    public String list(@AuthenticationPrincipal UserPrincipal principal, Model model,
                       @RequestParam(defaultValue = "PENDING_REVIEW") SubmissionStatus status,
                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var result = service.getAdminSubmissions(principal.getId(), status, SubmissionController.paging(page, size));
        // Đang ở trang 3 mà số đóng góp giảm (vừa duyệt bớt) -> trang 3 trống: lùi về trang cuối còn dữ liệu.
        if (page > 0 && page >= result.getTotalPages()) {
            result = service.getAdminSubmissions(principal.getId(), status,
                    SubmissionController.paging(Math.max(0, result.getTotalPages() - 1), size));
        }
        model.addAttribute("submissionPage", result);
        model.addAttribute("status", status); // template dùng để tô đậm tab đang chọn và giữ status khi chuyển trang
        return "admin/submissions/list";
    }

    // Trang chi tiết: xem được mọi trạng thái; khu vực Duyệt/Từ chối chỉ hiện khi còn chờ (xem detail.html).
    @GetMapping("/{id}")
    public String detail(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id, Model model) {
        model.addAttribute("item", service.getAdminSubmission(principal.getId(), id));
        // Danh sách loài cho ô "Loài xác nhận" (chỉ hiện khi đóng góp còn chờ duyệt).
        model.addAttribute("speciesOptions", service.getSpeciesOptions(principal.getId()));
        return "admin/submissions/detail";
    }

    // Nút "Duyệt" (REQ-18). Form gửi speciesId = loài admin chọn trong ô "Loài xác nhận".
    // Thành công -> về hàng chờ kèm thông báo xanh; lỗi nghiệp vụ -> quay lại trang chi tiết kèm thông báo đỏ.
    @PostMapping("/{id}/approve")
    public String approve(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id,
                          @RequestParam(required = false) UUID speciesId, RedirectAttributes redirect) {
        try {
            service.approve(principal.getId(), id, speciesId);
        } catch (DuplicateApprovalException exception) {
            // E406: đóng góp vẫn chờ duyệt. Điền sẵn lý do vào ô Từ chối, admin tự bấm nếu đồng ý.
            redirect.addFlashAttribute("reasonDraft", DuplicateApprovalException.SUGGESTED_REASON);
            return backToDetail(id, exception, redirect);
        } catch (ResponseStatusException exception) {
            return backToDetail(id, exception, redirect);
        }
        redirect.addFlashAttribute("successMessage", "Đã duyệt đóng góp. Người gửi sẽ nhận được thông báo.");
        return "redirect:/admin/submissions";
    }

    // Nút "Từ chối" (REQ-18). Form gửi reason = lý do admin nhập; service kiểm tra 5-500 ký tự.
    @PostMapping("/{id}/reject")
    public String reject(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id,
                         @RequestParam(required = false) String reason, RedirectAttributes redirect) {
        try {
            service.reject(principal.getId(), id, reason);
        } catch (ResponseStatusException exception) {
            // Giữ lại chữ admin đã gõ để không phải nhập lại sau khi trang tải lại.
            redirect.addFlashAttribute("reasonDraft", reason);
            return backToDetail(id, exception, redirect);
        }
        redirect.addFlashAttribute("successMessage", "Đã từ chối đóng góp. Người gửi sẽ nhận được lý do.");
        return "redirect:/admin/submissions";
    }

    // Lỗi 400/409 (E401, E402, E403...) là lỗi admin sửa được -> hiện câu báo lỗi trên trang chi tiết.
    // 404 (đóng góp không tồn tại) và lỗi 5xx thì ném tiếp để Spring hiện trang lỗi, giống SpeciesPageController.
    private String backToDetail(UUID id, ResponseStatusException exception, RedirectAttributes redirect) {
        if (!exception.getStatusCode().is4xxClientError() || exception.getStatusCode().value() == 404) {
            throw exception;
        }
        redirect.addFlashAttribute("errorMessage", exception.getReason());
        return "redirect:/admin/submissions/" + id;
    }
}
