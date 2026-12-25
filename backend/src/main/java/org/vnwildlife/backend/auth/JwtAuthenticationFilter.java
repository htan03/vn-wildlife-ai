package org.vnwildlife.backend.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.filter.OncePerRequestFilter;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.io.IOException;
import java.util.Collections;
import java.util.UUID;

public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtTokenService tokens;
    private final UserRepository users;

    public JwtAuthenticationFilter(JwtTokenService tokens, UserRepository users) {
        this.tokens = tokens;
        this.users = users;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // Cho phép đăng nhập lại bằng email/password ngay cả khi client còn đính kèm token cũ đã hết hạn.
        return "POST".equals(request.getMethod())
                && (request.getContextPath() + "/api/auth/login").equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        var headers = Collections.list(request.getHeaders(HttpHeaders.AUTHORIZATION));
        if (headers.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }
        String header = headers.getFirst();
        if (headers.size() != 1 || header.length() > 8192
                || !header.matches("(?i)Bearer [A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")) {
            unauthorized(response);
            return;
        }
        String token = header.substring(7);
        UUID userId;
        try {
            userId = tokens.verifyAndGetUserId(token);
        } catch (JwtException | IllegalArgumentException exception) {
            // Không ghi token vào log.
            unauthorized(response);
            return;
        }
        var user = users.findById(userId).orElse(null);
        // Chỉ kiểm tra ACTIVE là chưa đủ: sau khi mở khóa, token cấp trước lúc khóa sẽ dùng lại được.
        if (user == null || user.getStatus() != UserStatus.ACTIVE
                || !tokens.matchesVersion(token, user.getTokenVersion())) {
            unauthorized(response);
            return;
        }
        // Tái sử dụng principal có UUID mà controller hiện tại đã nhận, kể cả controller submission.
        // Tên lớp cũ là UserPrincipal nhưng dữ liệu bên trong hỗ trợ cả USER và ADMIN.
        var principal = new UserPrincipal(user);
        principal.eraseCredentials();
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities());
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }

    public static void unauthorized(HttpServletResponse response) throws IOException {
        SecurityContextHolder.clearContext();
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        response.setContentType("application/problem+json;charset=UTF-8");
        response.getWriter().write("{\"status\":401,\"detail\":\"Cần đăng nhập bằng Bearer token hợp lệ; token có thể đã hết hạn hoặc tài khoản không còn hoạt động\"}");
    }
}
