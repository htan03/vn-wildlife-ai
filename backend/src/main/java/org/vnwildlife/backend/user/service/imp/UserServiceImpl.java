package org.vnwildlife.backend.user.service.imp;

import org.springframework.http.HttpStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.dto.CreateUserRequest;
import org.vnwildlife.backend.user.dto.UpdateUserRequest;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.UserService;

import java.util.Locale;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserServiceImpl(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public Page<UserResponse> getAll(int page, int size, String keyword, UserRole role, UserStatus status) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page phải >= 0, size phải từ 1 đến 100");
        }
        String pattern = null;
        if (keyword != null && !keyword.isBlank()) {
            // Tìm chuỗi nguyên văn: ký tự %, _ và ! không được mở rộng thành wildcard.
            pattern = "%" + keyword.strip().toLowerCase(Locale.ROOT)
                    .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        }
        return userRepository.search(pattern, role, status,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")))
                .map(UserResponse::forAdmin);
    }

    @Override
    public UserResponse getById(UUID id) {
        return UserResponse.forAdmin(requireUser(id));
    }

    @Override
    @Transactional
    public UserResponse create(CreateUserRequest request) {
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw duplicateEmail();
        }
        User user = new User(request.email(), passwordEncoder.encode(request.password()), request.displayName());
        // Entity hiện có tự gán USER và ACTIVE; request không được quyết định hai trường này.
        return UserResponse.forAdmin(userRepository.saveAndFlush(user));
    }

    @Override
    @Transactional
    public UserResponse update(UUID id, UpdateUserRequest request) {
        User user = requireUser(id);
        if (userRepository.existsByEmailIgnoreCaseAndIdNot(request.email(), id)) {
            throw duplicateEmail();
        }
        user.updateProfile(request.displayName(), request.email());
        return UserResponse.forAdmin(userRepository.saveAndFlush(user));
    }

    @Override
    @Transactional
    public UserResponse block(UUID id, UUID currentUserId) {
        User user = requireUser(id);
        if (id.equals(currentUserId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Không thể tự khóa tài khoản đang đăng nhập");
        }
        user.changeStatus(UserStatus.BLOCKED);
        return UserResponse.forAdmin(userRepository.saveAndFlush(user));
    }

    @Override
    @Transactional
    public UserResponse unblock(UUID id) {
        User user = requireUser(id);
        user.changeStatus(UserStatus.ACTIVE);
        return UserResponse.forAdmin(userRepository.saveAndFlush(user));
    }

    private ResponseStatusException duplicateEmail() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Email đã được sử dụng");
    }

    private User requireUser(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Không tìm thấy người dùng"
                ));
    }
}
