package org.vnwildlife.backend.admin.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import java.security.Principal;
import org.vnwildlife.backend.auth.AdminPrincipal;

@Controller
@RequestMapping("/admin")
public class AdminPageController {

    @GetMapping("/login")
    public String loginPage() {
        return "admin/login";
    }

    @GetMapping({"", "/", "/dashboard"})
    public String dashboard(Model model, Principal principal) {
        model.addAttribute("email", principal.getName());

        return "admin/dashboard";
    }

    @GetMapping("/users")
    public String users(Model model, @AuthenticationPrincipal AdminPrincipal principal) {
        model.addAttribute("email", principal.getUsername());
        model.addAttribute("currentUserId", principal.getId());
        model.addAttribute("pageTitle", "Người dùng");
        return "admin/users";
    }
}
