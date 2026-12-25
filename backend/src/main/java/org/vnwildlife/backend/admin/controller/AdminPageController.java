package org.vnwildlife.backend.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.security.Principal;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.dashboard.dto.DashboardResponse;
import org.vnwildlife.backend.dashboard.service.DashboardService;

@Controller
@RequestMapping("/admin")
public class AdminPageController {
    private final DashboardService dashboardService;

    public AdminPageController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/login")
    public String loginPage() {
        return "admin/login";
    }

    @GetMapping({"", "/", "/dashboard"})
    public String dashboard(Model model, Principal principal) {
        model.addAttribute("email", principal.getName());

        // Tên trong dấu "" phải khớp với tên dùng trong dashboard.html
        DashboardResponse overview = dashboardService.getOverview();
        model.addAttribute("pendingCount", overview.pendingCount());
        model.addAttribute("approvedCount", overview.approvedCount());
        model.addAttribute("taxonCount", overview.taxonCount());
        model.addAttribute("userCount", overview.userCount());
        model.addAttribute("pendingSubmissions", overview.pendingSubmissions());

        return "admin/dashboard";
    }

    @GetMapping("/users")
    public String users(Model model, @AuthenticationPrincipal UserPrincipal principal) {
        model.addAttribute("email", principal.getUsername());
        model.addAttribute("currentUserId", principal.getId());
        model.addAttribute("pageTitle", "Người dùng");
        return "admin/users";
    }

    // Bản đồ nội bộ (REQ-28). Trang chỉ là khung; các điểm do admin-map.js gọi API để lấy.
    @GetMapping("/map")
    public String map(Model model, Principal principal) {
        model.addAttribute("email", principal.getName());
        model.addAttribute("pageTitle", "Bản đồ nội bộ");
        return "admin/map";
    }
}
