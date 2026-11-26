package org.vnwildlife.backend.auth.controller;

import jakarta.validation.Valid;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.user.dto.CreateUserRequest;
import org.vnwildlife.backend.user.service.UserService;

@RestController
@RequestMapping("/api/auth")
public class AccountController {
    private final UserService users;

    public AccountController(UserService users) {
        this.users = users;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public void register(@Valid @RequestBody CreateUserRequest request) {
        try {
            // Service chuẩn hóa việc tạo USER/ACTIVE và băm mật khẩu. JWT được cấp ở bước đăng nhập.
            users.create(request);
        } catch (DataIntegrityViolationException concurrentInsert) {
            // Hai yêu cầu có thể cùng vượt qua bước kiểm tra email trước khi một giao dịch ghi xong.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email đã được sử dụng", concurrentInsert);
        }
    }
}
