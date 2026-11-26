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

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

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

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            DaoAuthenticationProvider authenticationProvider,
            UserRepository userRepository,
            @Value("${app.cors.allowed-origin-patterns:http://localhost:[*],http://127.0.0.1:[*]}") List<String> allowedOrigins
    ) throws Exception {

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
                .authenticationProvider(authenticationProvider)
                .addFilterBefore(new ActiveUserFilter(userRepository), AuthorizationFilter.class)
                .exceptionHandling(exceptions -> exceptions
                        .defaultAuthenticationEntryPointFor((request, response, exception) -> {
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

                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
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

                        // Đóng góp và ảnh luôn cần phiên xác thực; quyền sở hữu được kiểm tra tiếp trong service.
                        .requestMatchers("/api/submissions", "/api/me/submissions", "/api/me/submissions/**").authenticated()

                        .requestMatchers(
                                "/admin/**",
                                "/api/admin/**",
                                "/api/users",
                                "/api/users/**"
                        ).hasRole("ADMIN")

                        .anyRequest().denyAll()
                )

                .formLogin(form -> form
                        .loginPage("/admin/login")
                        .loginProcessingUrl("/admin/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .defaultSuccessUrl("/admin/dashboard", true)
                        .failureUrl("/admin/login?error")
                        .permitAll()
                )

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
