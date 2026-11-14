package org.vnwildlife.backend.user.service;

import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.dto.CreateUserRequest;
import org.vnwildlife.backend.user.dto.UpdateUserRequest;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.springframework.data.domain.Page;

import java.util.UUID;

public interface UserService {

    Page<UserResponse> getAll(int page, int size, String keyword, UserRole role, UserStatus status);

    UserResponse getById(UUID id);

    UserResponse create(CreateUserRequest request);

    UserResponse update(UUID id, UpdateUserRequest request);

    UserResponse block(UUID id, UUID currentUserId);

    UserResponse unblock(UUID id);
}
