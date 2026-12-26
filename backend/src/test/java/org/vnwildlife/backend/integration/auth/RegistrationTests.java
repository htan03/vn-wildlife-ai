package org.vnwildlife.backend.integration.auth;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.vnwildlife.backend.user.repository.UserRepository;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:registration;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always", "spring.sql.init.encoding=UTF-8", "spring.sql.init.schema-locations=classpath:db/manual/schema.sql"
})
class RegistrationTests {
    private static final String WEB_ORIGIN = "http://localhost:54321";
    @Autowired WebApplicationContext context;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder encoder;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
    }

    @Test
    void createsOnlyAnAccountThenRequiresSeparateLogin() throws Exception {
        var account = """
                {"displayName":"  Mai Nguyễn  ","email":"  Mai@example.org ","password":"Test-pass123"}
                """;
        mvc.perform(post("/api/auth/register").header("Origin", WEB_ORIGIN)
                        .contentType(MediaType.APPLICATION_JSON).content(account))
                .andExpect(status().isCreated()).andExpect(content().string(""))
                .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN))
                .andExpect(header().doesNotExist("Set-Cookie"));
        var stored = users.findByEmailIgnoreCase("mai@example.org").orElseThrow();
        assertEquals("mai@example.org", stored.getEmail());
        assertTrue(encoder.matches("Test-pass123", stored.getPasswordHash()));
        mvc.perform(post("/api/auth/register").header("Origin", WEB_ORIGIN).contentType(MediaType.APPLICATION_JSON)
                        .content(account.replace("Mai@example.org", "MAI@example.org")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value("Email đã được sử dụng"))
                .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN));
        mvc.perform(get("/api/me").header("Origin", WEB_ORIGIN)).andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN));

        var login = mvc.perform(post("/api/auth/login").header("Origin", WEB_ORIGIN).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"email":"mai@example.org","password":"Test-pass123"}
                            """)).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN)).andReturn();
        String token = JsonMapper.builder().build().readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
        mvc.perform(get("/api/me").header("Origin", WEB_ORIGIN).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Mai Nguyễn"))
                .andExpect(header().string("Access-Control-Allow-Origin", WEB_ORIGIN))
                .andExpect(jsonPath("$.role").value("USER")).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void rotatesRefreshTokenAndRevokesItAfterLogoutOrAccountLock() throws Exception {
        var mapper = JsonMapper.builder().build();
        var account = "{\"displayName\":\"Refresh Tester\",\"email\":\"refresh@example.org\",\"password\":\"Test-pass123\"}";
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(account))
                .andExpect(status().isCreated());
        var request = post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"refresh@example.org\",\"password\":\"Test-pass123\"}");
        var login = mapper.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        var old = login.get("refreshToken").asText();
        var accessExpiry = java.time.Instant.parse(login.get("expiresAt").asText());
        var refreshExpiry = java.time.Instant.parse(login.get("refreshExpiresAt").asText());
        var gap = java.time.Duration.between(accessExpiry, refreshExpiry).toSeconds();
        assertTrue(Math.abs(gap - (7 * 86400 - 900)) <= 2);
        var refresh = mapper.readTree(mvc.perform(refreshRequest("refresh", old))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.expiresIn").value(900)).andReturn().getResponse().getContentAsString());
        var rotated = refresh.get("refreshToken").asText();
        assertNotEquals(old, rotated);
        assertEquals(login.get("refreshExpiresAt"), refresh.get("refreshExpiresAt"));
        mvc.perform(refreshRequest("refresh", old)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").header("Authorization", "Bearer " + refresh.get("accessToken").asText()))
                .andExpect(status().isOk());

        mvc.perform(refreshRequest("logout", rotated)).andExpect(status().isNoContent());
        mvc.perform(refreshRequest("refresh", rotated)).andExpect(status().isUnauthorized());

        var expired = mapper.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("refreshToken").asText();
        jdbc.update("update auth_refresh_sessions set expires_at = ? where id = ?",
                java.time.OffsetDateTime.now().minusMinutes(1), java.util.UUID.fromString(expired.substring(0, 36)));
        mvc.perform(refreshRequest("refresh", expired)).andExpect(status().isUnauthorized());

        var beforeLock = mapper.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("refreshToken").asText();
        var user = users.findByEmailIgnoreCase("refresh@example.org").orElseThrow();
        user.changeStatus(org.vnwildlife.backend.user.enums.UserStatus.BLOCKED);
        users.saveAndFlush(user);
        mvc.perform(refreshRequest("refresh", beforeLock)).andExpect(status().isUnauthorized());
        user.changeStatus(org.vnwildlife.backend.user.enums.UserStatus.ACTIVE);
        users.saveAndFlush(user);
        mvc.perform(refreshRequest("refresh", beforeLock)).andExpect(status().isUnauthorized());
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder refreshRequest(
            String action, String token) {
        return post("/api/auth/" + action).contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"" + token + "\"}");
    }

    @Test
    void allowsBrowserPreflightBeforeAuthentication() throws Exception {
        // Trình duyệt chưa gửi JWT ở OPTIONS. Hai host này đều có thể là nơi Flutter Web đang chạy.
        for (String origin : new String[]{WEB_ORIGIN, "http://127.0.0.1:58765"}) {
            for (String path : new String[]{"/api/auth/register", "/api/auth/login"}) {
                mvc.perform(options(path).header("Origin", origin)
                                .header("Access-Control-Request-Method", "POST")
                                .header("Access-Control-Request-Headers", "content-type"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Access-Control-Allow-Origin", origin))
                        .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
            }
            for (String path : new String[]{"/api/me", "/api/me/avatar"}) {
                mvc.perform(options(path).header("Origin", origin)
                                .header("Access-Control-Request-Method", "GET")
                                .header("Access-Control-Request-Headers", "authorization"))
                        .andExpect(status().isOk())
                        .andExpect(header().string("Access-Control-Allow-Origin", origin));
            }
        }
    }

    @Test
    void rejectsUnconfiguredOriginsMethodsAndHeaders() throws Exception {
        mvc.perform(options("/api/auth/register").header("Origin", "https://untrusted.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        mvc.perform(options("/api/me").header("Origin", WEB_ORIGIN)
                        .header("Access-Control-Request-Method", "DELETE"))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/me").header("Origin", WEB_ORIGIN)
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "x-user-id"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsInvalidInputAndClientAssignedPermissions() throws Exception {
        String valid = """
                {"displayName":"An","email":"other@example.org","password":"Test-pass123"}
                """.strip();
        for (String input : new String[]{valid.replace("Test-pass123", "short"),
                valid.replace("other@example.org", "invalid"),
                valid.replace("}", ",\"role\":\"ADMIN\"}"), valid.replace("}", ",\"status\":\"ACTIVE\"}")}) {
            mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(input))
                    .andExpect(status().isBadRequest());
        }
        // E107: phản hồi nêu ô bị sai. E108: phản hồi cho biết có trường không được phép.
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(valid.replace("Test-pass123", "short")))
                .andExpect(jsonPath("$.errors[0]").value(org.hamcrest.Matchers.startsWith("password")));
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content(valid.replace("}", ",\"role\":\"ADMIN\"}")))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("trường không được phép")));
        assertFalse(users.existsByEmailIgnoreCase("other@example.org"));
    }
}
