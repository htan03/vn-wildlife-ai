package org.vnwildlife.backend.auth.service;

import org.vnwildlife.backend.auth.dto.LoginRequest;
import org.vnwildlife.backend.auth.dto.LoginResponse;
import org.vnwildlife.backend.user.dto.UserResponse;

import java.util.UUID;

public interface AuthService {
    LoginResponse login(LoginRequest request);
    UserResponse getCurrentUser(UUID authenticatedUserId);
    UserResponse updateDisplayName(UUID authenticatedUserId, String displayName);
}
