package org.vnwildlife.backend.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.filter.OncePerRequestFilter;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.io.IOException;

public class ActiveUserFilter extends OncePerRequestFilter {
    private final UserRepository userRepository;

    public ActiveUserFilter(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                  FilterChain chain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            // UUID không đổi khi admin sửa email, nên vẫn kiểm tra đúng tài khoản của phiên.
            // Phiên cũ chưa chứa UUID phải đăng nhập lại để xác định tài khoản an toàn.
            User currentUser = authentication.getPrincipal() instanceof UserPrincipal principal
                    ? userRepository.findById(principal.getId()).orElse(null) : null;
            // Khóa rồi mở khóa trước khi phiên này gửi request tiếp theo: trạng thái đã là ACTIVE,
            // nhưng phiên bản token khác nên phiên cũ vẫn bị kết thúc (REQ-25).
            if (currentUser == null || currentUser.getStatus() != UserStatus.ACTIVE
                    || ((UserPrincipal) authentication.getPrincipal()).getTokenVersion() != currentUser.getTokenVersion()) {
                new SecurityContextLogoutHandler()  .logout(request, response, authentication);
                if (request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
                    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                    response.setContentType("application/problem+json;charset=UTF-8");
                    response.getWriter().write("{\"status\":401,\"detail\":\"Tài khoản không còn hoạt động; vui lòng đăng nhập lại\"}");
                } else {
                    response.sendRedirect(request.getContextPath() + "/admin/login?error");
                }
                return;
            }
            // Làm mới email và quyền từ database, không lưu lại mật khẩu băm trong phiên.
            UserPrincipal principal = new UserPrincipal(currentUser);
            principal.eraseCredentials();
            UsernamePasswordAuthenticationToken refreshed = UsernamePasswordAuthenticationToken.authenticated(
                    principal, null, principal.getAuthorities());
            refreshed.setDetails(authentication.getDetails());
            SecurityContextHolder.getContext().setAuthentication(refreshed);
        }
        chain.doFilter(request, response);
    }
}
