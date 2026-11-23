package org.vnwildlife.backend.config;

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
import org.vnwildlife.backend.auth.JwtAuthenticationFilter;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.user.repository.UserRepository;

@Configuration
public class ApiSecurityConfig {
    @Bean
    @Order(1)
    public SecurityFilterChain apiSecurityFilterChain(HttpSecurity http, JwtTokenService tokens,
                                                     UserRepository users) throws Exception {
        http.securityMatcher("/api/auth/**", "/api/me", "/api/me/**", "/api/submissions", "/api/submissions/**")
                // API mobile chỉ xác thực bằng header Bearer, không đọc hoặc ghi SecurityContext vào session.
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(new NullSecurityContextRepository()))
                .requestCache(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                // Chỉ tắt CSRF trong chain không dùng cookie này
                .csrf(AbstractHttpConfigurer::disable)
                .addFilterBefore(new JwtAuthenticationFilter(tokens, users), UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> JwtAuthenticationFilter.unauthorized(response))
                        .accessDeniedHandler((request, response, exception) -> {
                            response.setStatus(403);
                            response.setContentType("application/problem+json;charset=UTF-8");
                            response.getWriter().write("{\"status\":403,\"detail\":\"Không đủ quyền truy cập\"}");
                        }))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/me", "/api/me/avatar", "/api/me/submissions", "/api/me/submissions/**").authenticated()
                        .requestMatchers(HttpMethod.PUT, "/api/me/avatar").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/submissions").authenticated()
                        .anyRequest().denyAll());
        return http.build();
    }
}
