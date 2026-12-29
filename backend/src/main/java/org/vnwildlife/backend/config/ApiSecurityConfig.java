package org.vnwildlife.backend.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.context.NullSecurityContextRepository;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.vnwildlife.backend.auth.JwtAuthenticationFilter;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.util.List;

// Class cấu hình bảo mật cho app flutter (JWT)
@Configuration
public class ApiSecurityConfig {
    @Bean
    // Xét chain nay trước chain của SecurityConfig.
    @Order(1)
    public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, JwtTokenService tokens,
                                                     UserRepository users,
                                                     @Value("${app.cors.allowed-origin-patterns:http://localhost:[*],http://127.0.0.1:[*]}")
                                                     List<String> allowedOrigins) throws Exception {
        // Chỉ nhận các đường dẫn api trong securityMatcher, khác chuyển sang chain của SecurityConfig.
        http.securityMatcher("/api/health", "/api/auth/**", "/api/me", "/api/me/**", "/api/submissions", "/api/submissions/**", "/api/map/**")
                // Trình duyệt gửi OPTIONS trước POST JSON hoặc request có Bearer.
                // Xử lý CORS trước bộ lọc JWT để request kiểm tra trước nhận được phản hồi hợp lệ.
                .cors(cors -> cors.configurationSource(apiCorsConfiguration(allowedOrigins)))
                // API mobile chỉ xác thực bằng header Bearer, không đọc hoặc ghi SecurityContext vào session.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // Mỗi request phải tự mang JWT theo không dùng session.
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                // Tắt formLogin, httpBasic, logout, csrf. Những thứ này dành cho trình duyệt dùng cookie; app dùng JWT nên không cần.
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .csrf(AbstractHttpConfigurer::disable)
                // Bộ lọc đọc header Authorization: Bearer..., kiểm tra JWT, rồi tạo UserPrincipal để controller lấy userId bằng @AuthenticationPrincipal.
                .addFilterBefore(new JwtAuthenticationFilter(tokens, users), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> JwtAuthenticationFilter.unauthorized(response))
                        .accessDeniedHandler((request, response, exception) -> {
                            response.setStatus(403);
                            response.setContentType("application/problem+json;charset=UTF-8");
                            response.getWriter().write("{\"status\":403,\"detail\":\"Không đủ quyền truy cập\"}");
                        }))
                // Danh sách phân quyền cho phép và không cho phép.
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/register", "/api/auth/refresh", "/api/auth/logout").permitAll() // everyone
                        .requestMatchers(HttpMethod.GET, "/api/me", "/api/me/avatar", "/api/me/submissions", "/api/me/submissions/**").authenticated() // phải có JWT, chỉ kiểm tra đã đăng nhập chưa
                        .requestMatchers(HttpMethod.PUT, "/api/me/avatar").authenticated()
                        .requestMatchers(HttpMethod.DELETE, "/api/me/avatar").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/submissions").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/me/notifications", "/api/me/notifications/**").authenticated()
                        .requestMatchers(HttpMethod.PATCH, "/api/me/notifications/*/read").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/me/diary", "/api/me/diary/**").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/map/density", "/api/map/species",
                                "/api/map/regions", "/api/map/regions/*").authenticated()
                        .anyRequest().denyAll()); // còn lại chặn hết
        return http.build();
    }

    private CorsConfigurationSource apiCorsConfiguration(List<String> allowedOrigins) {
        var configuration = new CorsConfiguration();
        // Flutter Web dùng cổng thay đổi mỗi lần chạy. Chỉ cho các origin được cấu hình.
        configuration.setAllowedOriginPatterns(allowedOrigins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Content-Type", "Authorization"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(600L);
        var source = new UrlBasedCorsConfigurationSource();
        // Chỉ ảnh đại diện được phép DELETE. Đăng ký trước "/api/**" vì Spring dùng dòng khớp đầu tiên.
        var avatar = new CorsConfiguration(configuration);
        // Gán danh sách mới, không dùng addAllowedMethod: bản sao dùng chung danh sách với bản gốc,
        // thêm vào đây sẽ mở DELETE cho mọi API.
        avatar.setAllowedMethods(List.of("GET", "PUT", "DELETE", "OPTIONS"));
        source.registerCorsConfiguration("/api/me/avatar", avatar);
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }
}
