package org.vnwildlife.backend.submission.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.submission.service.SubmissionService;
import java.util.UUID;

@Controller
@RequestMapping("/admin/submissions")
public class SubmissionPageController {
    private final SubmissionService service;
    public SubmissionPageController(SubmissionService service) { this.service = service; }

    @ModelAttribute
    public void common(Model model, @AuthenticationPrincipal UserPrincipal principal) {
        model.addAttribute("email", principal.getUsername());
        model.addAttribute("pageTitle", "Đóng góp");
    }

    @GetMapping
    public String list(@AuthenticationPrincipal UserPrincipal principal, Model model,
                       @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var result = service.getPendingAdminSubmissions(principal.getId(), SubmissionController.paging(page, size));
        if (page > 0 && page >= result.getTotalPages()) {
            result = service.getPendingAdminSubmissions(principal.getId(), SubmissionController.paging(Math.max(0, result.getTotalPages() - 1), size));
        }
        model.addAttribute("submissionPage", result);
        return "admin/submissions/list";
    }

    @GetMapping("/{id}")
    public String detail(@AuthenticationPrincipal UserPrincipal principal, @PathVariable UUID id, Model model) {
        model.addAttribute("item", service.getAdminSubmission(principal.getId(), id));
        return "admin/submissions/detail";
    }
}
