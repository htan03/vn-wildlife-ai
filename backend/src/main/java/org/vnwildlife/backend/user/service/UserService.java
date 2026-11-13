package org.vnwildlife.backend.user.service;

import org.vnwildlife.backend.user.dto.UserResponse;

import java.util.List;
import java.util.UUID;

public interface UserService {

    List<UserResponse> getAll();

    UserResponse getById(UUID id);
}