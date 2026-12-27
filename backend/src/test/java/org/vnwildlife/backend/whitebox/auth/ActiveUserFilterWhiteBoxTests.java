package org.vnwildlife.backend.whitebox.auth;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.auth.ActiveUserFilter;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của ActiveUserFilter.doFilterInternal (WB-20).
// Bộ lọc này chặn phiên quản trị khi tài khoản đã bị khóa hoặc bị thu hồi (REQ-25).
class ActiveUserFilterWhiteBoxTests {
    private static final UUID ADMIN_ID = UUID.fromString("cccccccc-1234-4234-8234-123456789012");

    private UserRepository users;
    private FilterChain chain;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private User admin;
    private Authentication login;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        chain = mock(FilterChain.class);
        session = new MockHttpSession();
        response = new MockHttpServletResponse();
        useUrl("/api/admin/users");

        // Mặc định: quản trị viên đang hoạt động, phiên còn hiệu lực. Mỗi test chỉ làm sai một điều kiện.
        admin = new User("admin@vnwildlife.test", "$hash", "Quản trị");
        ReflectionTestUtils.setField(admin, "id", ADMIN_ID);
        ReflectionTestUtils.setField(admin, "role", UserRole.ADMIN);
        when(users.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        UserPrincipal principal = new UserPrincipal(admin);
        login = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
    }

    @AfterEach
    void clearLogin() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void path1_activeAdmin_continues() throws Exception {
        // WB-20-01: đi hết hàm; email mới trong database được đưa vào phiên.
        ReflectionTestUtils.setField(admin, "email", "moi@vnwildlife.test");
        run(login);

        verify(chain).doFilter(request, response);
        UserPrincipal refreshed = (UserPrincipal) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        assertEquals("moi@vnwildlife.test", refreshed.getUsername());
        assertNull(refreshed.getPassword()); // không giữ mật khẩu băm trong phiên
        assertFalse(session.isInvalid());
    }

    @Test
    void path2_noLogin_continues() throws Exception {
        // WB-20-02: chưa đăng nhập -> để bước phân quyền phía sau xử lý.
        run(null);
        assertSkipped();
    }

    @Test
    void path3_notAuthenticated_continues() throws Exception {
        // WB-20-03: có thông tin đăng nhập nhưng chưa được xác thực.
        run(UsernamePasswordAuthenticationToken.unauthenticated(login.getPrincipal(), null));
        assertSkipped();
    }

    @Test
    void path4_anonymous_continues() throws Exception {
        // WB-20-04: khách ẩn danh do Spring Security tạo.
        run(new AnonymousAuthenticationToken("key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        assertSkipped();
    }

    @Test
    void path5_oldPrincipalType_unauthorized() throws Exception {
        // WB-20-05: phiên cũ không chứa mã người dùng -> phải đăng nhập lại.
        run(UsernamePasswordAuthenticationToken.authenticated("admin@vnwildlife.test", null, login.getAuthorities()));
        assertApiRejected();
        verifyNoInteractions(users);
    }

    @Test
    void path6_missingUser_unauthorized() throws Exception {
        // WB-20-06: tài khoản không còn trong database.
        when(users.findById(ADMIN_ID)).thenReturn(Optional.empty());
        run(login);
        assertApiRejected();
    }

    @Test
    void path7_blocked_unauthorized() throws Exception {
        // WB-20-07: tài khoản bị khóa. Giữ nguyên phiên bản token để chỉ nhánh trạng thái chặn lại.
        ReflectionTestUtils.setField(admin, "status", UserStatus.BLOCKED);
        run(login);
        assertApiRejected();
    }

    @Test
    void path8_oldVersion_unauthorized() throws Exception {
        // WB-20-08: khóa rồi mở khóa -> tài khoản ACTIVE nhưng phiên cũ vẫn bị kết thúc.
        admin.changeStatus(UserStatus.BLOCKED);
        admin.changeStatus(UserStatus.ACTIVE);
        run(login);
        assertApiRejected();
    }

    @Test
    void path9_blockedOnWebPage_redirectsToLogin() throws Exception {
        // WB-20-09: cùng lý do bị chặn nhưng đang mở trang web -> chuyển về trang đăng nhập.
        useUrl("/admin/users");
        admin.changeStatus(UserStatus.BLOCKED);
        run(login);

        assertEquals("/admin/login?error", response.getRedirectedUrl());
        assertSessionEnded();
    }

    private void useUrl(String url) {
        request = new MockHttpServletRequest("GET", url);
        request.setSession(session);
    }

    private void run(Authentication authentication) throws Exception {
        SecurityContextHolder.getContext().setAuthentication(authentication);
        new ActiveUserFilter(users).doFilter(request, response, chain);
    }

    private void assertSkipped() throws Exception {
        verify(chain).doFilter(request, response);
        verifyNoInteractions(users);
        assertFalse(session.isInvalid());
    }

    private void assertApiRejected() throws Exception {
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("vui lòng đăng nhập lại"));
        assertSessionEnded();
    }

    private void assertSessionEnded() throws Exception {
        assertTrue(session.isInvalid());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain, never()).doFilter(any(), any());
    }
}
