package org.vnwildlife.backend.whitebox.auth;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.auth.JwtAuthenticationFilter;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của JwtAuthenticationFilter.doFilterInternal (WB-12).
// Dịch vụ token và repository là mock, nên từng nhánh của bộ lọc được kiểm tra riêng.
class JwtFilterWhiteBoxTests {
    private static final UUID USER_ID = UUID.fromString("bbbbbbbb-1234-4234-8234-123456789012");
    private static final String TOKEN = "aaa.bbb.ccc";

    private JwtTokenService tokens;
    private UserRepository users;
    private JwtAuthenticationFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private FilterChain chain;
    private User user;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        tokens = mock(JwtTokenService.class);
        users = mock(UserRepository.class);
        chain = mock(FilterChain.class);
        filter = new JwtAuthenticationFilter(tokens, users);
        request = new MockHttpServletRequest("GET", "/api/me");
        response = new MockHttpServletResponse();

        // Mặc định mọi thứ hợp lệ; mỗi test chỉ làm sai đúng một điều kiện.
        user = new User("user01@vnwildlife.test", "$hash", "An");
        ReflectionTestUtils.setField(user, "id", USER_ID);
        when(tokens.verifyAndGetUserId(TOKEN)).thenReturn(USER_ID);
        when(tokens.matchesVersion(TOKEN, 0)).thenReturn(true);
        when(users.findById(USER_ID)).thenReturn(Optional.of(user));
    }

    @AfterEach
    void clearLogin() {
        // Thông tin đăng nhập gắn với luồng chạy: phải xóa để không ảnh hưởng test khác.
        SecurityContextHolder.clearContext();
    }

    @Test
    void path1_validToken_authenticates() throws Exception {
        // WB-12-01: đi hết hàm.
        run("Bearer " + TOKEN);

        verify(chain).doFilter(request, response);
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        assertTrue(authentication.isAuthenticated());
        assertEquals(USER_ID, ((UserPrincipal) authentication.getPrincipal()).getId());
    }

    @Test
    void path2_noHeader_continues() throws Exception {
        // WB-12-02: không gửi token -> vẫn đi tiếp nhưng chưa đăng nhập (API công khai cần nhánh này).
        run();

        verify(chain).doFilter(request, response);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verifyNoInteractions(tokens, users);
    }

    @Test
    void path3_twoHeaders_unauthorized() throws Exception {
        // WB-12-03: gửi hai header Authorization.
        run("Bearer " + TOKEN, "Bearer " + TOKEN);
        assertUnauthorizedBeforeVerify();
    }

    @Test
    void path4_longHeader_unauthorized() throws Exception {
        // WB-12-04: đúng mẫu "Bearer a.b.c" nhưng dài 8193 ký tự, để chỉ điều kiện độ dài bị vi phạm.
        String start = "Bearer aaa.bbb.";
        run(start + "c".repeat(8193 - start.length()));
        assertUnauthorizedBeforeVerify();
    }

    @Test
    void path5_badFormat_unauthorized() throws Exception {
        // WB-12-05: không phải kiểu Bearer.
        run("Basic abc");
        assertUnauthorizedBeforeVerify();
    }

    @Test
    void path6_invalidToken_unauthorized() throws Exception {
        // WB-12-06: token đúng dạng nhưng hết hạn hoặc sai chữ ký.
        when(tokens.verifyAndGetUserId(TOKEN)).thenThrow(new JwtException("hết hạn"));
        run("Bearer " + TOKEN);
        assertUnauthorized();
        verifyNoInteractions(users);
    }

    @Test
    void path7_missingUser_unauthorized() throws Exception {
        // WB-12-07: token còn hạn nhưng tài khoản không còn.
        when(users.findById(USER_ID)).thenReturn(Optional.empty());
        run("Bearer " + TOKEN);
        assertUnauthorized();
    }

    @Test
    void path8_blocked_unauthorized() throws Exception {
        // WB-12-08: tài khoản đang bị khóa. Cho phiên bản token khớp để chỉ nhánh trạng thái chặn lại.
        user.changeStatus(UserStatus.BLOCKED);
        when(tokens.matchesVersion(TOKEN, 1)).thenReturn(true);
        run("Bearer " + TOKEN);
        assertUnauthorized();
    }

    @Test
    void path9_oldVersion_unauthorized() throws Exception {
        // WB-12-09: khóa rồi mở khóa, tài khoản ACTIVE nhưng token cũ vẫn không dùng được (REQ-25).
        user.changeStatus(UserStatus.BLOCKED);
        user.changeStatus(UserStatus.ACTIVE);
        run("Bearer " + TOKEN);
        assertUnauthorized();
        verify(tokens).matchesVersion(TOKEN, 1);
    }

    private void run(String... headers) throws Exception {
        for (String header : headers) {
            request.addHeader("Authorization", header);
        }
        filter.doFilter(request, response, chain);
    }

    private void assertUnauthorizedBeforeVerify() throws Exception {
        assertUnauthorized();
        verifyNoInteractions(tokens, users); // chặn ngay, chưa giải mã token
    }

    private void assertUnauthorized() throws Exception {
        assertEquals(401, response.getStatus());
        assertEquals("Bearer", response.getHeader("WWW-Authenticate"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain, never()).doFilter(any(), any());
    }
}
