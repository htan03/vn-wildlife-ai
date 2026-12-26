package org.vnwildlife.backend.auth.controller;

import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.auth.dto.LoginRequest;
import org.vnwildlife.backend.auth.dto.LoginResponse;
import org.vnwildlife.backend.auth.dto.RefreshTokenRequest;
import org.vnwildlife.backend.auth.service.RefreshSessionService;
import org.vnwildlife.backend.auth.service.AuthService;
import org.vnwildlife.backend.user.dto.UpdateDisplayNameRequest;
import org.vnwildlife.backend.user.dto.UserResponse;

@RestController
public class AuthController {
    private final AuthService authService;

    private final RefreshSessionService refreshSessions;

    public AuthController(AuthService authService, RefreshSessionService refreshSessions) {
        this.authService = authService;
        this.refreshSessions = refreshSessions;
    }

    @PostMapping("/api/auth/refresh")
    public ResponseEntity<LoginResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(refreshSessions.refresh(request.refreshToken()));
    }

    @PostMapping("/api/auth/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        refreshSessions.logout(request.refreshToken());
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @PostMapping("/api/auth/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        // Trả JSON chứa token, không tạo session hoặc chuyển hướng sang dashboard admin.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(authService.login(request));
    }

    @GetMapping("/api/me")
    public UserResponse currentUser(@AuthenticationPrincipal UserPrincipal principal) {
        // UUID lấy từ token đã xác minh và tài khoản đã được filter kiểm tra
        return authService.getCurrentUser(principal.getId());
    }

    @PatchMapping("/api/me")
    public UserResponse updateDisplayName(@AuthenticationPrincipal UserPrincipal principal,
                                          @Valid @RequestBody UpdateDisplayNameRequest request) {
        // Spring Security cung cấp chủ sở hữu từ JWT đã xác thực, form chỉ cung cấp tên mới.
        return authService.updateDisplayName(principal.getId(), request.displayName());
    }
}
