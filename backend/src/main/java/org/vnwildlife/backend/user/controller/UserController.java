package org.vnwildlife.backend.user.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.vnwildlife.backend.auth.AdminPrincipal;
import org.vnwildlife.backend.user.dto.CreateUserRequest;
import org.vnwildlife.backend.user.dto.UpdateUserRequest;
import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.dto.UserPageResponse;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.service.UserService;

import java.util.UUID;

@RestController
@RequestMapping({"/api/users", "/api/admin/users"})
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public UserPageResponse getAll(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) UserRole role,
            @RequestParam(required = false) UserStatus status) {
        return UserPageResponse.from(userService.getAll(page, size, keyword, role, status));
    }

    @GetMapping("/{id}")
    public UserResponse getById(@PathVariable("id") UUID id) {
        return userService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        return userService.create(request);
    }

    @PutMapping("/{id}")
    public UserResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest request) {
        return userService.update(id, request);
    }

    @PatchMapping("/{id}/block")
    public UserResponse block(@PathVariable UUID id, @AuthenticationPrincipal AdminPrincipal principal) {
        return userService.block(id, principal.getId());
    }

    @PatchMapping("/{id}/unblock")
    public UserResponse unblock(@PathVariable UUID id) {
        return userService.unblock(id);
    }
}
