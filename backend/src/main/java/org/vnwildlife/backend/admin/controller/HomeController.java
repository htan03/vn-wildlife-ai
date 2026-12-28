package org.vnwildlife.backend.admin.controller;

import org.hibernate.annotations.ConcreteProxy;
import org.springframework.web.bind.annotation.GetMapping;

@ConcreteProxy
public class HomeController {
    // Chưa đăng nhập thì Spring Security tự chuyển sang /admin/login.
    @GetMapping("/")
    public String home() {
        return "redirect:/admin/dashboard";
    }
}
