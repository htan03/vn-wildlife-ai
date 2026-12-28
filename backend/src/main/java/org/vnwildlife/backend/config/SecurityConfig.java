package org.vnwildlife.backend.config;

import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.vnwildlife.backend.auth.ActiveUserFilter;
import org.vnwildlife.backend.auth.AdminUserDetailsService;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import java.util.List;


// Class cấu hình bảo mật cho web admin (SESSION)
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // Hash pass khi đăng ký và so khớp đăng nhập. DB chỉ lưu chuỗi đã băm.
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Bộ kiểm tra đăng nhập của trang admin: tìm user (qua AdminUserDetailsService) rồi so mật khẩu bằng passwordEncoder
    @Bean
    public DaoAuthenticationProvider authenticationProvider(
            AdminUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder
    ) {
        DaoAuthenticationProvider provider =
                new DaoAuthenticationProvider(userDetailsService);

        provider.setPasswordEncoder(passwordEncoder);

        return provider;
    }

    // Chuỗi bảo mật cho web admin dùng SESSION + CSRF.
    // Nhận các request không khớp ApiSecurityConfig (@Order(1), dùng JWT cho app Flutter)
    // Request đi qua lần lượt từ (1) đến (6)
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            DaoAuthenticationProvider authenticationProvider,
            UserRepository userRepository,
            @Value("${app.cors.allowed-origin-patterns:http://localhost:[*],http://127.0.0.1:[*]}") List<String> allowedOrigins
    ) throws Exception {

        // (1) CORS: chỉ mở GET cho danh mục loài + ảnh loài (Flutter Web đọc wiki).
        // Hai đường dẫn Wiki thuộc chain này vì trang admin còn dùng session để xem ảnh loài ẩn.
        // Flutter Web chỉ cần GET công khai từ các origin giao diện đã cấu hình.
        var wiki = new CorsConfiguration();
        wiki.setAllowedOriginPatterns(allowedOrigins);
        wiki.setAllowedMethods(List.of("GET"));
        wiki.setAllowCredentials(false);
        var corsSource = new UrlBasedCorsConfigurationSource();
        corsSource.registerCorsConfiguration("/api/species/**", wiki);
        corsSource.registerCorsConfiguration("/media/species/**", wiki);
        http.cors(cors -> cors.configurationSource(corsSource))
                // Dùng bộ kiểm tra đăng nhập admin (tìm user + so mật khẩu BCrypt)
                .authenticationProvider(authenticationProvider)
                // (2) ActiveUserFilter: chặn tài khoản bị khóa, kể cả khi session vẫn còn
                .addFilterBefore(new ActiveUserFilter(userRepository), AuthorizationFilter.class)
                // (4) Xử lý lỗi: /api/... trả JSON, trang web trả 403 thường
                .exceptionHandling(exceptions -> exceptions
                        // Chưa đăng nhập -> 401
                        .defaultAuthenticationEntryPointFor((request, response, exception) -> {
                            // Không đủ quyền hoặc sai CSRF -> 403 (riêng API đóng góp chưa đăng nhập -> 401)
                            response.setStatus(401);
                            response.setContentType("application/problem+json;charset=UTF-8");
                            response.getWriter().write("{\"status\":401,\"detail\":\"Vui lòng đăng nhập\"}");
                        }, request -> request.getRequestURI().startsWith(request.getContextPath() + "/api/"))
                        .accessDeniedHandler((request, response, exception) -> {
                            if (request.getRequestURI().startsWith(request.getContextPath() + "/api/")) {
                                String path = request.getRequestURI().substring(request.getContextPath().length());
                                var authentication = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                                boolean submissionAnonymous = (path.equals("/api/submissions") || path.startsWith("/api/me/submissions"))
                                        && (authentication == null || authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken);
                                // POST thiếu cả phiên đăng nhập và CSRF vẫn trả 401 cho API đóng góp.
                                response.setStatus(submissionAnonymous ? 401 : 403);
                                response.setContentType("application/problem+json;charset=UTF-8");
                                response.getWriter().write(submissionAnonymous ? "{\"status\":401,\"detail\":\"Vui lòng đăng nhập\"}"
                                        : "{\"status\":403,\"detail\":\"Không đủ quyền hoặc CSRF không hợp lệ\"}");
                            } else {
                                response.sendError(403);
                            }
                        }))

                // (3) Phân quyền: xét từ trên xuống, gặp dòng khớp đầu tiên là dừng
                .authorizeHttpRequests(auth -> auth
                        // Ai cũng vào được: trang login, css/js/ảnh, trang lỗi
                        .requestMatchers(
                                "/",
                                "/admin/login",
                                "/css/**",
                                "/js/**",
                                "/images/**",
                                "/fonts/**",
                                "/error"
                        ).permitAll()

                        // Chỉ công khai API đọc danh mục và ảnh; thao tác ghi vẫn cần ADMIN và CSRF.
                        .requestMatchers(HttpMethod.GET, "/api/species", "/api/species/**",
                                "/media/species/**").permitAll()

                        // Cần đăng nhập: đóng góp (quyền sở hữu kiểm tra tiếp ở service)
                        .requestMatchers("/api/submissions", "/api/me/submissions", "/api/me/submissions/**").authenticated()

                        // Chỉ cho ADMIN: trang quản trị và API quản trị
                        .requestMatchers(
                                "/admin/**",
                                "/api/admin/**",
                                "/api/users",
                                "/api/users/**"
                        ).hasRole("ADMIN")

                        .anyRequest().denyAll()
                )

                // (5) Đăng nhập: bằng form HTML
                .formLogin(form -> form
                        .loginPage("/admin/login")
                        .loginProcessingUrl("/admin/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .defaultSuccessUrl("/admin/dashboard", true)
                        .failureUrl("/admin/login?error")
                        .permitAll()
                )

                // (6) Đăng xuất: hủy session, xóa cookie
                .logout(logout -> logout
                        .logoutUrl("/admin/logout")
                        .logoutSuccessUrl("/admin/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll()
                );

        return http.build();
    }
}
