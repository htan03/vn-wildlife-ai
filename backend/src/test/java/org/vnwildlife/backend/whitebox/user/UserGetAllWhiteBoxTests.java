package org.vnwildlife.backend.whitebox.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.imp.UserServiceImpl;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

// Mỗi test tương ứng một đường cơ bản của UserServiceImpl.getAll (Bảng 5.6).
// UserRepository được giả lập để kiểm tra tham số truy vấn; không dùng database.
@ExtendWith(MockitoExtension.class)
class UserGetAllWhiteBoxTests {
    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    UserServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new UserServiceImpl(userRepository, passwordEncoder);
    }

    @Test
    void path1_validKeyword() {
        // WB-B-05: pilot 1F-2F-3F-5-6T-7T-8-9-10; từ khóa có khoảng trắng, chữ hoa và ký tự _.
        User an = new User("an@vnwildlife.test", "$hash", "Nguyen_A");
        when(userRepository.search(any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(an)));

        Page<UserResponse> res = service.getAll(0, 20, " Nguyen_A ", UserRole.USER, UserStatus.ACTIVE);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        // Dòng 9–10: cắt khoảng trắng, đổi chữ thường, thoát _ thành !_ và bọc bằng %.
        verify(userRepository).search(eq("%nguyen!_a%"), eq(UserRole.USER),
                eq(UserStatus.ACTIVE), pageable.capture());
        assertEquals(0, pageable.getValue().getPageNumber());
        assertEquals(20, pageable.getValue().getPageSize());
        assertEquals(Sort.Direction.DESC,
                pageable.getValue().getSort().getOrderFor("createdAt").getDirection());
        assertEquals(1, res.getTotalElements());
        assertEquals("an@vnwildlife.test", res.getContent().get(0).email());
    }

    @Test
    void path2_negativePage() {
        // WB-B-06: lật nút 1, đường 1T-4-10, page = -1.
        assertBadRequest(-1, 20);
    }

    @Test
    void path3_sizeTooSmall() {
        // WB-B-07: lật nút 2, đường 1F-2T-4-10, size = 0.
        assertBadRequest(0, 0);
    }

    @Test
    void path4_sizeTooLarge() {
        // WB-B-08: lật nút 3, đường 1F-2F-3T-4-10, size = 101.
        assertBadRequest(0, 101);
    }

    @Test
    void path5_nullKeyword() {
        // WB-B-09: lật nút 6, đường 1F-2F-3F-5-6F-9-10; không có từ khóa nên pattern giữ null.
        when(userRepository.search(any(), any(), any(), any(Pageable.class))).thenReturn(Page.empty());

        service.getAll(0, 20, null, null, null);

        verify(userRepository).search(isNull(), isNull(), isNull(), any(Pageable.class));
    }

    @Test
    void path6_blankKeyword() {
        // WB-B-10: lật nút 7, đường 1F-2F-3F-5-6T-7F-9-10; từ khóa chỉ có khoảng trắng.
        when(userRepository.search(any(), any(), any(), any(Pageable.class))).thenReturn(Page.empty());

        service.getAll(0, 20, "   ", null, null);

        verify(userRepository).search(isNull(), isNull(), isNull(), any(Pageable.class));
    }

    private void assertBadRequest(int page, int size) {
        // E504: HTTP 400 và không truy vấn database khi tham số phân trang sai.
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service.getAll(page, size, null, null, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verifyNoInteractions(userRepository);
    }
}
