package org.vnwildlife.backend.integration.user;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.auth.AdminUserDetailsService;
import org.vnwildlife.backend.config.SecurityConfig;
import org.vnwildlife.backend.user.controller.UserController;
import org.vnwildlife.backend.user.controller.UserExceptionHandler;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.UserService;
import org.vnwildlife.backend.user.service.imp.UserServiceImpl;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@ContextConfiguration(classes = UserManagementTests.TestConfig.class)
class UserManagementTests {
    private static final UUID ADMIN_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String CREATE_JSON = """
            {"displayName":"  Test User  ","email":" TEST@example.com ","password":"ValidPass123!"}
            """;
    private static final String UPDATE_JSON = """
            {"displayName":"Updated User","email":"test@example.com"}
            """;

    @Configuration
    @EnableWebMvc
    @Import({SecurityConfig.class, AdminUserDetailsService.class, UserController.class,
            UserExceptionHandler.class, TokenController.class})
    static class TestConfig {
        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        UserService userService(UserRepository repository, PasswordEncoder encoder) {
            return new UserServiceImpl(repository, encoder);
        }
    }

    // Chỉ dùng trong test để lấy CSRF; không thêm endpoint vào ứng dụng thật.
    @RestController
    static class TokenController {
        @GetMapping("/admin/login")
        String token(CsrfToken token) {
            return token.getToken();
        }
    }

    private MockMvc mvc;
    private UserRepository repository;
    private PasswordEncoder encoder;
    private User admin;
    private User user;
    private MockHttpSession adminSession;

    @BeforeEach
    void setUp(WebApplicationContext context) {
        repository = context.getBean(UserRepository.class);
        encoder = context.getBean(PasswordEncoder.class);
        reset(repository);
        // Không khởi tạo datasource: tất cả thao tác lưu chỉ đi vào repository giả lập.
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        admin = account(ADMIN_ID, "admin@example.com", UserRole.ADMIN);
        user = account(USER_ID, "test@example.com", UserRole.USER);
        when(repository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(repository.findById(USER_ID)).thenReturn(Optional.of(user));
        when(repository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            if (saved.getId() == null) {
                ReflectionTestUtils.setField(saved, "id", UUID.randomUUID());
                ReflectionTestUtils.setField(saved, "createdAt", Instant.now());
            }
            return saved;
        });
        when(repository.search(any(), any(), any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(user)));
        adminSession = sessionFor(admin);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/admin/users", "/api/users"})
    void protectsBothEndpointGroups(String base) throws Exception {
        mvc.perform(get(base)).andExpect(status().isUnauthorized());
        mvc.perform(get(base).session(sessionFor(user))).andExpect(status().isForbidden());
        mvc.perform(get(base).session(adminSession)).andExpect(status().isOk());
        mvc.perform(get(base + "/" + USER_ID).session(sessionFor(user)))
                .andExpect(status().isForbidden());
        for (String action : List.of("create", "update", "block", "unblock")) {
            MockHttpSession userSession = sessionFor(user);
            mvc.perform(withCsrf(actionRequest(base, action), userSession))
                    .andExpect(status().isForbidden());
        }
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void listsUsersWithPaginationAndCombinedFilters() throws Exception {
        mvc.perform(get("/api/admin/users").session(adminSession)
                        .param("page", "2").param("size", "5")
                        .param("keyword", "  Te%_!  ").param("role", "USER").param("status", "ACTIVE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].displayName").value("Test User"))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist());
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).search(eq("%te!%!_!!%"), eq(UserRole.USER), eq(UserStatus.ACTIVE), pageable.capture());
        assertEquals(2, pageable.getValue().getPageNumber());
        assertEquals(5, pageable.getValue().getPageSize());
        assertNotNull(pageable.getValue().getSort().getOrderFor("id"));
    }

    @Test
    void readsUserDetailsWithoutCredentials() throws Exception {
        mvc.perform(get("/api/admin/users/" + USER_ID).session(adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(USER_ID.toString()))
                .andExpect(jsonPath("$.email").value("test@example.com"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void createsUserWithEncodedPasswordAndServerDefaults() throws Exception {
        mvc.perform(withCsrf(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_JSON), adminSession))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.displayName").value("Test User"))
                .andExpect(jsonPath("$.email").value("test@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(repository).saveAndFlush(saved.capture());
        assertNotEquals("ValidPass123!", saved.getValue().getPasswordHash());
        assertTrue(encoder.matches("ValidPass123!", saved.getValue().getPasswordHash()));
    }

    @Test
    void rejectsDuplicateEmailWhenCreating() throws Exception {
        when(repository.existsByEmailIgnoreCase("test@example.com")).thenReturn(true);
        mvc.perform(withCsrf(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_JSON), adminSession))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("Email đã được sử dụng"));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void allowsOwnEmailWhenUpdatingAndPreservesRolePasswordAndStatus() throws Exception {
        String hash = user.getPasswordHash();
        user.changeStatus(UserStatus.BLOCKED);
        mvc.perform(withCsrf(put("/api/admin/users/" + USER_ID).contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_JSON), adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Updated User"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.status").value("BLOCKED"));
        verify(repository).existsByEmailIgnoreCaseAndIdNot("test@example.com", USER_ID);
        assertEquals(hash, user.getPasswordHash());
    }

    @Test
    void rejectsAnotherUsersEmailWhenUpdating() throws Exception {
        when(repository.existsByEmailIgnoreCaseAndIdNot("test@example.com", USER_ID)).thenReturn(true);
        mvc.perform(withCsrf(put("/api/admin/users/" + USER_ID).contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_JSON), adminSession)).andExpect(status().isConflict());
        assertEquals("Test User", user.getDisplayName());
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"role", "status", "passwordHash"})
    void rejectsClientControlledFieldsWhenCreating(String field) throws Exception {
        String json = CREATE_JSON.strip().replace("}", ",\"" + field + "\":\"ADMIN\"}");
        mvc.perform(withCsrf(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content(json), adminSession)).andExpect(status().isBadRequest());
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"role", "status", "password", "passwordHash"})
    void rejectsProtectedFieldsWhenUpdating(String field) throws Exception {
        String json = UPDATE_JSON.strip().replace("}", ",\"" + field + "\":\"ADMIN\"}");
        mvc.perform(withCsrf(put("/api/admin/users/" + USER_ID).contentType(MediaType.APPLICATION_JSON)
                        .content(json), adminSession)).andExpect(status().isBadRequest());
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"displayName\":\" \",\"email\":\"test@example.com\",\"password\":\"ValidPass123!\"}",
            "{\"displayName\":\"Test\",\"email\":\"bad-email\",\"password\":\"ValidPass123!\"}",
            "{\"displayName\":\"Test\",\"email\":\"test@example.com\",\"password\":\"short\"}",
            "{}", "{bad-json}"
    })
    void rejectsInvalidCreateData(String json) throws Exception {
        mvc.perform(withCsrf(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content(json), adminSession)).andExpect(status().isBadRequest());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsPasswordExceedingBcryptByteLimit() throws Exception {
        String json = "{\"displayName\":\"Test\",\"email\":\"test@example.com\",\"password\":\""
                + "ắ".repeat(25) + "\"}";
        mvc.perform(withCsrf(post("/api/admin/users").contentType(MediaType.APPLICATION_JSON)
                        .content(json), adminSession)).andExpect(status().isBadRequest());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void blocksAndUnblocksUserIdempotently() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(withCsrf(patch("/api/admin/users/" + USER_ID + "/block"), adminSession))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("BLOCKED"));
        }
        for (int i = 0; i < 2; i++) {
            mvc.perform(withCsrf(patch("/api/admin/users/" + USER_ID + "/unblock"), adminSession))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        }
    }

    @Test
    void preventsSelfBlockingAfterChangingOwnEmail() throws Exception {
        mvc.perform(withCsrf(put("/api/admin/users/" + ADMIN_ID).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Admin\",\"email\":\"new-admin@example.com\"}"), adminSession))
                .andExpect(status().isOk());
        clearInvocations(repository);
        mvc.perform(withCsrf(patch("/api/admin/users/" + ADMIN_ID + "/block"), adminSession))
                .andExpect(status().isBadRequest());
        assertEquals(UserStatus.ACTIVE, admin.getStatus());
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"read", "update", "block", "unblock"})
    void returnsNotFoundForUnknownUser(String action) throws Exception {
        UUID missing = UUID.randomUUID();
        String path = "/api/admin/users/" + missing;
        MockHttpServletRequestBuilder request = switch (action) {
            case "update" -> put(path).contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON);
            case "block" -> patch(path + "/block");
            case "unblock" -> patch(path + "/unblock");
            default -> get(path);
        };
        mvc.perform(withCsrf(request, adminSession)).andExpect(status().isNotFound());
        verify(repository, never()).saveAndFlush(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "role=OWNER", "status=DELETED", "page=abc"})
    void rejectsInvalidListParameters(String query) throws Exception {
        String[] parts = query.split("=");
        mvc.perform(get("/api/admin/users").session(adminSession).param(parts[0], parts[1]))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInvalidUuid() throws Exception {
        mvc.perform(get("/api/admin/users/not-a-uuid").session(adminSession)).andExpect(status().isBadRequest());
    }

    @Test
    void requiresCsrfForMutations() throws Exception {
        mvc.perform(post("/api/admin/users").session(adminSession)
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_JSON))
                .andExpect(status().isForbidden());
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void revokesBlockedSessionAndDoesNotRestoreItOnUnblock() throws Exception {
        User otherAdmin = account(UUID.randomUUID(), "other-admin@example.com", UserRole.ADMIN);
        when(repository.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));
        MockHttpSession otherSession = sessionFor(otherAdmin);
        mvc.perform(get("/api/admin/users").session(otherSession)).andExpect(status().isOk());
        mvc.perform(withCsrf(patch("/api/admin/users/" + otherAdmin.getId() + "/block"), adminSession))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/users").session(otherSession)).andExpect(status().isUnauthorized());
        assertTrue(otherSession.isInvalid());
        mvc.perform(withCsrf(patch("/api/admin/users/" + otherAdmin.getId() + "/unblock"), adminSession))
                .andExpect(status().isOk());
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }

    // Khóa rồi mở khóa ngay, trước khi phiên kia gửi request nào: phiên cũ vẫn phải kết thúc.
    @Test
    void endsOldAdminSessionEvenWhenUnblockedBeforeItsNextRequest() throws Exception {
        User otherAdmin = account(UUID.randomUUID(), "other-admin@example.com", UserRole.ADMIN);
        when(repository.findById(otherAdmin.getId())).thenReturn(Optional.of(otherAdmin));
        MockHttpSession otherSession = sessionFor(otherAdmin);
        for (String action : new String[]{"block", "unblock"}) {
            mvc.perform(withCsrf(patch("/api/admin/users/" + otherAdmin.getId() + "/" + action), adminSession))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/admin/users").session(otherSession)).andExpect(status().isUnauthorized());
        assertTrue(otherSession.isInvalid());
        mvc.perform(get("/api/admin/users").session(sessionFor(otherAdmin))).andExpect(status().isOk());
    }

    @Test
    void revokesDeletedAccountsAndOutdatedAdminAuthority() throws Exception {
        ReflectionTestUtils.setField(admin, "role", UserRole.USER);
        mvc.perform(get("/api/admin/users").session(adminSession)).andExpect(status().isForbidden());
        when(repository.findById(ADMIN_ID)).thenReturn(Optional.empty());
        mvc.perform(get("/api/admin/users").session(adminSession)).andExpect(status().isUnauthorized());
        assertTrue(adminSession.isInvalid());
    }

    @Test
    void keepsExistingAdminLoginAndRejectsBlockedLogin() throws Exception {
        when(repository.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(admin));
        MockHttpSession session = new MockHttpSession();
        mvc.perform(withCsrf(post("/admin/login").param("email", "admin@example.com")
                        .param("password", "ValidPass123!"), session))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/dashboard"));
        mvc.perform(get("/api/admin/users").session(session)).andExpect(status().isOk());
        admin.changeStatus(UserStatus.BLOCKED);
        MockHttpSession blockedSession = new MockHttpSession();
        mvc.perform(withCsrf(post("/admin/login").param("email", "admin@example.com")
                        .param("password", "ValidPass123!"), blockedSession))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/login?error"));
        mvc.perform(get("/api/admin/users").session(blockedSession)).andExpect(status().isUnauthorized());
    }

    @Test
    void doesNotIntroduceLoginForRegularUsers() throws Exception {
        when(repository.findByEmailIgnoreCase("test@example.com")).thenReturn(Optional.of(user));
        MockHttpSession session = new MockHttpSession();
        mvc.perform(withCsrf(post("/admin/login").param("email", "test@example.com")
                        .param("password", "ValidPass123!"), session))
                .andExpect(redirectedUrl("/admin/login?error"));
    }

    private User account(UUID id, String email, UserRole role) {
        User account = new User(email, encoder.encode("ValidPass123!"), "Test User");
        ReflectionTestUtils.setField(account, "id", id);
        ReflectionTestUtils.setField(account, "role", role);
        ReflectionTestUtils.setField(account, "createdAt", Instant.parse("2026-01-01T00:00:00Z"));
        return account;
    }

    private MockHttpSession sessionFor(User account) {
        UserPrincipal principal = new UserPrincipal(account);
        principal.eraseCredentials();
        SecurityContext securityContext = SecurityContextHolder.createEmptyContext();
        securityContext.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                principal, null, principal.getAuthorities()));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, securityContext);
        return session;
    }

    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request,
                                                  MockHttpSession session) throws Exception {
        String token = mvc.perform(get("/admin/login").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return request.session(session).header("X-CSRF-TOKEN", token);
    }

    private MockHttpServletRequestBuilder actionRequest(String base, String action) {
        return switch (action) {
            case "create" -> post(base).contentType(MediaType.APPLICATION_JSON).content(CREATE_JSON);
            case "update" -> put(base + "/" + USER_ID).contentType(MediaType.APPLICATION_JSON).content(UPDATE_JSON);
            case "block" -> patch(base + "/" + USER_ID + "/block");
            default -> patch(base + "/" + USER_ID + "/unblock");
        };
    }
}
