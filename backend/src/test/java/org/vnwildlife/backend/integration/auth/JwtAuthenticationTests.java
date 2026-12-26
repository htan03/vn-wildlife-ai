package org.vnwildlife.backend.integration.auth;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.core.convert.ConversionService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.*;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.vnwildlife.backend.auth.AdminUserDetailsService;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.auth.controller.*;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.auth.service.imp.AuthServiceImpl;
import org.vnwildlife.backend.auth.service.RefreshSessionRepository;
import org.vnwildlife.backend.auth.service.RefreshSessionService;
import org.vnwildlife.backend.config.*;
import org.vnwildlife.backend.submission.controller.*;
import org.vnwildlife.backend.submission.dto.SubmissionResponse;
import org.vnwildlife.backend.submission.service.SubmissionService;
import org.vnwildlife.backend.user.controller.*;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.*;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.imp.UserServiceImpl;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Chạy controller, chữ ký JWT, hai filter chain và PasswordEncoder thật; repository hoàn toàn giả lập.
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = JwtAuthenticationTests.TestConfig.class)
@TestPropertySource(properties = {"app.jwt.secret-base64=amF2YS10ZXN0LWp3dC1rZXktMzItYnl0ZXMtbWluaW11bS0xMjM0NTY=",
        "app.jwt.issuer=test-backend", "app.jwt.audience=test-flutter", "app.jwt.access-token-ttl=PT15M"})
class JwtAuthenticationTests {
    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, ApiSecurityConfig.class, AdminUserDetailsService.class, JwtTokenService.class,
            AuthServiceImpl.class, RefreshSessionService.class, AuthController.class, AuthExceptionHandler.class,
            UserController.class, UserServiceImpl.class, UserExceptionHandler.class,
            SubmissionController.class, SubmissionExceptionHandler.class, CsrfController.class})
    static class TestConfig {
        // Context MVC tối giản cần bộ chuyển đổi của Boot để đọc cấu hình Duration giống ứng dụng thật.
        @Bean static ConversionService conversionService() { return ApplicationConversionService.getSharedInstance(); }
        @Bean RefreshSessionRepository refreshSessions() { return mock(RefreshSessionRepository.class); }
        @Bean UserRepository userRepository() { return mock(UserRepository.class); }
        @Bean SubmissionService submissionService() { return mock(SubmissionService.class); }
    }

    @RestController
    static class CsrfController {
        // Endpoint thử chỉ tồn tại trong test để lấy CSRF cho form admin.
        @GetMapping("/admin/login") String csrf(CsrfToken csrf) { return csrf.getToken(); }
    }

    private final JsonMapper json = JsonMapper.builder().build();
    private MockMvc mvc;
    private UserRepository users;
    private SubmissionService submissions;
    private PasswordEncoder encoder;
    private JwtTokenService tokens;
    private User user, admin;

    @BeforeEach
    void setUp(WebApplicationContext context) {
        users = context.getBean(UserRepository.class);
        submissions = context.getBean(SubmissionService.class);
        encoder = context.getBean(PasswordEncoder.class);
        tokens = context.getBean(JwtTokenService.class);
        reset(users, submissions);
        user = account("user@example.test", UserRole.USER);
        admin = account("admin@example.test", UserRole.ADMIN);
        when(users.findByEmailIgnoreCase(user.getEmail())).thenReturn(Optional.of(user));
        when(users.findByEmailIgnoreCase(admin.getEmail())).thenReturn(Optional.of(admin));
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(users.findById(admin.getId())).thenReturn(Optional.of(admin));
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @Test
    void logsInRegularUserAndLoadsProfileWithoutSessionOrPasswordDisclosure() throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\" USER@EXAMPLE.TEST \",\"password\":\"ValidPass123!\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900)).andExpect(jsonPath("$.user.role").value("USER"))
                .andExpect(jsonPath("$.expiresAt").exists()).andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
                .andExpect(content().string(not(containsString("password"))))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE)).andReturn();
        assertNull(result.getRequest().getSession(false));
        String token = json.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
        assertEquals(user.getId(), tokens.verifyAndGetUserId(token));
        var profile = mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(user.getId().toString()))
                .andExpect(jsonPath("$.email").value(user.getEmail())).andExpect(jsonPath("$.passwordHash").doesNotExist()).andReturn();
        assertNull(profile.getRequest().getSession(false));
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void reportsBlockedAccountOnlyAfterCorrectCredentials() throws Exception {
        String wrongEmail = failedLogin("missing@example.test", "ValidPass123!");
        assertTrue(wrongEmail.contains("Email hoặc mật khẩu không hợp lệ"));
        assertEquals(wrongEmail, failedLogin(user.getEmail(), "WrongPass123!"));
        user.changeStatus(UserStatus.BLOCKED);
        // Bị khóa mà sai mật khẩu: vẫn là lỗi chung E103, không lộ tài khoản đang bị khóa.
        assertEquals(wrongEmail, failedLogin(user.getEmail(), "WrongPass123!"));
        // Bị khóa và đúng mật khẩu: E117, không có token.
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", user.getEmail(), "password", "ValidPass123!"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Tài khoản của bạn đã bị khóa. Vui lòng liên hệ quản trị viên."))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"email\":\"bad\",\"password\":\"ValidPass123!\"}",
            "{\"email\":\"user@example.test\",\"password\":\"\"}",
            "{\"email\":\"user@example.test\",\"password\":\"ValidPass123!\",\"role\":\"ADMIN\"}", "{bad-json"})
    void rejectsInvalidLoginDataAndUnknownFields(String body) throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        verify(users, never()).findByEmailIgnoreCase(anyString());
    }

    @Test
    void enforcesBcryptByteLimitAndKeepsPasswordWhitespace() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", user.getEmail(), "password", "á".repeat(37)))))
                .andExpect(status().isBadRequest());
        ReflectionTestUtils.setField(user, "passwordHash", encoder.encode(" ValidPass123! "));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", user.getEmail(), "password", " ValidPass123! "))))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"Basic abc", "Bearer ", "Bearer not-a-jwt", "Bearer a.b.c", "Bearer a.b.c extra"})
    void rejectsMalformedAuthorizationHeaders(String authorization) throws Exception {
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isUnauthorized()).andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
    }

    @Test
    void requiresHeaderAndRejectsTokenInQueryOrMultipleHeaders() throws Exception {
        String token = login(user);
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").param("access_token", token)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token + "x"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void reloadsProfileAndBlocksExistingTokenWhenAccountIsBlockedOrDeleted() throws Exception {
        String token = login(user);
        user.updateProfile("New Name", "new@example.test");
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("new@example.test"));
        user.changeStatus(UserStatus.BLOCKED);
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isUnauthorized());
        when(users.findById(user.getId())).thenReturn(Optional.empty());
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)).andExpect(status().isUnauthorized());
    }

    // REQ-25: mở khóa không khôi phục token cũ; chỉ lần đăng nhập mới tạo token dùng được.
    @Test
    void neverRestoresTokenIssuedBeforeBlocking() throws Exception {
        String oldToken = login(user);
        user.changeStatus(UserStatus.BLOCKED);
        user.changeStatus(UserStatus.ACTIVE);
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + oldToken)).andExpect(status().isUnauthorized());
        String newToken = login(user);
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken)).andExpect(status().isOk());
        // Mở khóa tài khoản đang ACTIVE không làm mất phiên hiện tại.
        user.changeStatus(UserStatus.ACTIVE);
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + newToken)).andExpect(status().isOk());
    }

    @Test
    void neverUsesAdminSessionForMobileApiOrCreatesAdminSessionFromJwt() throws Exception {
        String userToken = login(user);
        String adminToken = login(admin);
        MockHttpSession adminSession = adminSession();
        mvc.perform(get("/api/me").session(adminSession)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").session(adminSession).header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(user.getId().toString()));
        mvc.perform(get("/api/admin/users/" + user.getId()).header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/users/" + user.getId()).session(adminSession)).andExpect(status().isOk());
        // JWT request vừa rồi không thay đổi danh tính ADMIN lưu trong session sẵn có.
        var context = (org.springframework.security.core.context.SecurityContext)
                adminSession.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        assertEquals(admin.getId(), ((UserPrincipal) context.getAuthentication().getPrincipal()).getId());
        mvc.perform(patch("/api/admin/users/" + user.getId() + "/block").session(adminSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void preservesAdminFormLoginAndRejectsRegularUserOnAdminForm() throws Exception {
        MockHttpSession session = new MockHttpSession();
        var csrfResult = mvc.perform(get("/admin/login").session(session)).andReturn();
        var csrf = (CsrfToken) csrfResult.getRequest().getAttribute(CsrfToken.class.getName());
        mvc.perform(post("/admin/login").session(session).header(csrf.getHeaderName(), csrf.getToken())
                        .param("email", admin.getEmail()).param("password", "ValidPass123!"))
                .andExpect(redirectedUrl("/admin/dashboard"));
        mvc.perform(get("/api/admin/users/" + user.getId()).session(session)).andExpect(status().isOk());
        // Đăng nhập thành công làm mới CSRF; ca USER dùng một phiên riêng như một trình duyệt khác.
        MockHttpSession regularSession = new MockHttpSession();
        var regularCsrfResult = mvc.perform(get("/admin/login").session(regularSession)).andReturn();
        var regularCsrf = (CsrfToken) regularCsrfResult.getRequest().getAttribute(CsrfToken.class.getName());
        mvc.perform(post("/admin/login").session(regularSession).header(regularCsrf.getHeaderName(), regularCsrf.getToken())
                        .param("email", user.getEmail()).param("password", "ValidPass123!"))
                .andExpect(redirectedUrl("/admin/login?error"));
    }

    @Test
    void passesAuthenticatedUserToSubmissionWithoutCsrfOrSession() throws Exception {
        String token = login(user);
        when(submissions.createWithResult(eq(user.getId()), any(), any()))
                .thenReturn(new SubmissionService.CreationResult(mock(SubmissionResponse.class), true));
        byte[] metadata = json.writeValueAsBytes(Map.of("clientSubmissionId", UUID.randomUUID().toString(),
                "capturedAt", "2025-01-01T00:00:00Z", "modelVersion", "v1", "modelClassCode", "Exact_Code", "confidence", 0.87));
        var result = mvc.perform(multipart("/api/submissions").file(new MockMultipartFile("metadata", "", "application/json", metadata))
                        .file(new MockMultipartFile("image", "test.png", "image/png", new byte[]{1, 2, 3}))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isCreated()).andReturn();
        assertNull(result.getRequest().getSession(false));
        verify(submissions).createWithResult(eq(user.getId()), any(), any());
    }

    private String login(User account) throws Exception {
        var result = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", account.getEmail(), "password", "ValidPass123!"))))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String failedLogin(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.accessToken").doesNotExist())
                .andReturn().getResponse().getContentAsString();
    }

    private User account(String email, UserRole role) {
        var account = new User(email, encoder.encode("ValidPass123!"), "Người kiểm thử");
        ReflectionTestUtils.setField(account, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(account, "role", role);
        ReflectionTestUtils.setField(account, "createdAt", Instant.parse("2025-01-01T00:00:00Z"));
        return account;
    }

    private MockHttpSession adminSession() {
        var principal = new UserPrincipal(admin);
        principal.eraseCredentials();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        return session;
    }
}
