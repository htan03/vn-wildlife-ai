package org.vnwildlife.backend.integration.user;

import jakarta.servlet.Filter;
import jakarta.servlet.http.Part;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.media.LocalImageStorage;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;
import org.vnwildlife.backend.user.service.UserAvatarService;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Schema dùng chung, database H2 và thư mục ảnh độc lập với dữ liệu thật.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:avatar_tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always", "spring.sql.init.encoding=UTF-8", "spring.sql.init.schema-locations=classpath:db/manual/schema.sql",
        "spring.jpa.show-sql=false", "logging.level.org.hibernate.SQL=WARN"
})
class UserAvatarTests {
    @TempDir static Path avatarDirectory;

    @DynamicPropertySource
    static void storageDirectory(DynamicPropertyRegistry registry) {
        registry.add("app.users.avatar-directory", avatarDirectory::toString);
    }

    @Autowired WebApplicationContext context;
    @Autowired UserRepository users;
    @Autowired UserAvatarService avatars;
    @Autowired JwtTokenService tokens;
    @Autowired PlatformTransactionManager transactions;
    private MockMvc mvc;
    private User owner;
    private User other;
    private User admin;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        owner = account(UserRole.USER);
        other = account(UserRole.USER);
        admin = account(UserRole.ADMIN);
    }

    @Test
    void updatesOnlyTheAuthenticatedUsersDisplayName() throws Exception {
        avatars.replace(owner.getId(), image(0xffcc0000));
        String ownerToken = bearer(owner);
        String origin = "http://localhost:54321";
        for (String method : new String[]{"PATCH", "PUT"}) {
            String path = method.equals("PATCH") ? "/api/me" : "/api/me/avatar";
            mvc.perform(options(path).header("Origin", origin).header("Access-Control-Request-Method", method)
                            .header("Access-Control-Request-Headers", "authorization,content-type"))
                    .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));
        }
        mvc.perform(patch("/api/me").header(HttpHeaders.AUTHORIZATION, ownerToken).header("Origin", origin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"  Hải An  \"}"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin))
                .andExpect(jsonPath("$.id").value(owner.getId().toString()))
                .andExpect(jsonPath("$.displayName").value("Hải An")).andExpect(jsonPath("$.email").value(owner.getEmail()))
                .andExpect(jsonPath("$.avatarUrl").value("/api/me/avatar")).andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.displayName").value("Hải An"));
        assertEquals(other.getDisplayName(), users.findById(other.getId()).orElseThrow().getDisplayName());
    }

    @Test
    void rejectsInvalidProfileUpdatesAndInactiveSessions() throws Exception {
        String ownerToken = bearer(owner);
        String valid = "{\"displayName\":\"Mai\"}";
        for (String body : new String[]{"{}", "{\"displayName\":\"  \"}", "{\"displayName\":\"" + "x".repeat(101) + "\"}",
                "{\"displayName\":\"Mai\",\"email\":\"other@example.org\"}", "{\"displayName\":\"Mai\",\"role\":\"ADMIN\"}",
                "{\"displayName\":\"Mai\",\"id\":\"" + other.getId() + "\"}"}) {
            mvc.perform(patch("/api/me").header(HttpHeaders.AUTHORIZATION, ownerToken)
                            .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        mvc.perform(patch("/api/me").contentType(MediaType.APPLICATION_JSON).content(valid))
                .andExpect(status().isUnauthorized());
        owner.changeStatus(UserStatus.BLOCKED);
        users.saveAndFlush(owner);
        mvc.perform(patch("/api/me").header(HttpHeaders.AUTHORIZATION, ownerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(valid)).andExpect(status().isUnauthorized());
        assertEquals(owner.getDisplayName(), users.findById(owner.getId()).orElseThrow().getDisplayName());
    }

    @Test
    void exposesDefaultAndAllowsOwnerAndAdminToReadUploadedImage() throws Exception {
        String ownerToken = bearer(owner);
        var adminSession = session(admin);
        String adminUrl = "/api/admin/users/" + owner.getId() + "/avatar";
        mvc.perform(get("/api/me").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.avatarUrl").value(nullValue()));
        mvc.perform(get("/admin/users").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("data-default-avatar=\"/images/default-avatar.svg\"")))
                .andExpect(content().string(containsString("data-detail-avatar")));
        mvc.perform(get("/images/default-avatar.svg")).andExpect(status().isOk());

        mvc.perform(multipart(HttpMethod.PUT, "/api/me/avatar").file(image(0xffcc0000))
                        .header(HttpHeaders.AUTHORIZATION, ownerToken).param("userId", other.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(owner.getId().toString()))
                .andExpect(jsonPath("$.avatarUrl").value("/api/me/avatar"))
                .andExpect(jsonPath("$.avatarImageKey").doesNotExist());
        assertNull(users.findById(other.getId()).orElseThrow().getAvatarImageKey());
        mvc.perform(get("/api/admin/users/" + owner.getId()).session(adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.avatarUrl").value(adminUrl));
        byte[] asOwner = mvc.perform(get("/api/me/avatar").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse().getContentAsByteArray();
        mvc.perform(get(adminUrl).session(adminSession)).andExpect(status().isOk())
                .andExpect(content().bytes(asOwner));
        assertEquals(0xffcc0000, ImageIO.read(new ByteArrayInputStream(asOwner)).getRGB(0, 0));
        mvc.perform(get("/api/me/avatar").header(HttpHeaders.AUTHORIZATION, bearer(other)))
                .andExpect(status().isNotFound());
        mvc.perform(get(adminUrl).session(session(other))).andExpect(status().isForbidden());
        mvc.perform(get(adminUrl).header(HttpHeaders.AUTHORIZATION, bearer(other))).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsMissingUnsafeOversizedAndUnauthenticatedUploads() throws Exception {
        String ownerToken = bearer(owner);
        mvc.perform(multipart(HttpMethod.PUT, "/api/me/avatar").file(image(0xffcc0000)))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart(HttpMethod.PUT, "/api/me/avatar").header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, "/api/me/avatar")
                        .file(new MockMultipartFile("image", "avatar.png", "image/png", new byte[]{1, 2, 3}))
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, "/api/me/avatar").file(new MockMultipartFile("image", "avatar.png",
                        "image/png", new byte[(int) LocalImageStorage.MAX_BYTES + 1]))
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isPayloadTooLarge());
        owner.changeStatus(UserStatus.BLOCKED);
        users.saveAndFlush(owner);
        mvc.perform(multipart(HttpMethod.PUT, "/api/me/avatar").file(image(0xffcc0000))
                        .header(HttpHeaders.AUTHORIZATION, ownerToken))
                .andExpect(status().isUnauthorized());
        assertNull(users.findById(owner.getId()).orElseThrow().getAvatarImageKey());
    }

    @Test
    void keepsOldImageOnRollbackAndDeletesItOnlyAfterReplacementCommits() throws Exception {
        UUID id = owner.getId();
        avatars.replace(id, image(0xffcc0000));
        String firstKey = users.findById(id).orElseThrow().getAvatarImageKey();
        var transaction = new TransactionTemplate(transactions);
        String rolledBackKey = transaction.execute(status -> {
            avatars.replace(id, assertDoesNotThrow(() -> image(0xff0022cc)));
            String temporaryKey = users.findById(id).orElseThrow().getAvatarImageKey();
            assertTrue(Files.exists(avatarDirectory.resolve(temporaryKey)));
            assertTrue(Files.exists(avatarDirectory.resolve(firstKey)));
            status.setRollbackOnly();
            return temporaryKey;
        });
        assertEquals(firstKey, users.findById(id).orElseThrow().getAvatarImageKey());
        assertFalse(Files.exists(avatarDirectory.resolve(rolledBackKey)));
        assertTrue(Files.exists(avatarDirectory.resolve(firstKey)));

        avatars.replace(id, image(0xff0022cc));
        assertFalse(Files.exists(avatarDirectory.resolve(firstKey)));
        assertTrue(Files.exists(avatarDirectory.resolve(users.findById(id).orElseThrow().getAvatarImageKey())));
    }

    // REQ-04: gỡ ảnh của chính mình, xóa file; gỡ khi chưa có ảnh không báo lỗi.
    @Test
    void removesOnlyOwnAvatarAndItsFileAndIsSafeToRepeat() throws Exception {
        avatars.replace(owner.getId(), image(0xffcc0000));
        avatars.replace(other.getId(), image(0xff0022cc));
        String ownerKey = users.findById(owner.getId()).orElseThrow().getAvatarImageKey();
        String otherKey = users.findById(other.getId()).orElseThrow().getAvatarImageKey();
        String ownerToken = bearer(owner);
        String origin = "http://localhost:54321";

        // Không có JWT -> 401, ảnh còn nguyên. Flutter Web hỏi trước (OPTIONS) phải được cho phép.
        mvc.perform(delete("/api/me/avatar")).andExpect(status().isUnauthorized());
        assertTrue(Files.exists(avatarDirectory.resolve(ownerKey)));
        mvc.perform(options("/api/me/avatar").header("Origin", origin).header("Access-Control-Request-Method", "DELETE")
                        .header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));

        // Lần 2 gọi khi đã không còn ảnh: vẫn 200, kết quả như lần 1.
        for (int i = 0; i < 2; i++) {
            mvc.perform(delete("/api/me/avatar").header(HttpHeaders.AUTHORIZATION, ownerToken))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(owner.getId().toString()))
                    .andExpect(jsonPath("$.avatarUrl").value(nullValue()));
        }
        assertFalse(Files.exists(avatarDirectory.resolve(ownerKey)));
        mvc.perform(get("/api/me/avatar").header(HttpHeaders.AUTHORIZATION, ownerToken)).andExpect(status().isNotFound());
        // Ảnh của người khác không bị ảnh hưởng.
        assertEquals(otherKey, users.findById(other.getId()).orElseThrow().getAvatarImageKey());
        assertTrue(Files.exists(avatarDirectory.resolve(otherKey)));
    }

    // NFR-05: lưu database thất bại thì ảnh cũ còn nguyên cả dữ liệu lẫn file.
    @Test
    void keepsAvatarWhenRemovalRollsBack() throws Exception {
        avatars.replace(owner.getId(), image(0xffcc0000));
        String key = users.findById(owner.getId()).orElseThrow().getAvatarImageKey();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            avatars.remove(owner.getId());
            status.setRollbackOnly();
        });
        assertEquals(key, users.findById(owner.getId()).orElseThrow().getAvatarImageKey());
        assertTrue(Files.exists(avatarDirectory.resolve(key)));
    }

    // MockMvc không tự kiểm tra giới hạn 5 MB, nên giả lập lỗi mà Tomcat ném ra khi đọc file quá lớn.
    @Test
    void explainsWhenServerRejectsOversizedUpload() throws Exception {
        String ownerToken = bearer(owner);
        // Mỗi API có câu thông báo riêng theo SRS, Phụ lục A.1.
        var expected = Map.of("/api/me/avatar", "Ảnh tối đa 5 MB, kể cả sau xử lý metadata", // E113
                "/api/submissions", "Ảnh tối đa 5 MB, toàn bộ request tối đa 6 MB");           // E306
        for (String path : expected.keySet()) {
            mvc.perform(servletContext -> {
                        var request = new MockHttpServletRequest(servletContext,
                                path.endsWith("avatar") ? "PUT" : "POST", path) {
                            @Override
                            public Collection<Part> getParts() {
                                throw new IllegalStateException("The field image exceeds its maximum permitted size");
                            }
                        };
                        request.setContentType("multipart/form-data; boundary=test");
                        request.addHeader(HttpHeaders.AUTHORIZATION, ownerToken);
                        return request;
                    })
                    .andExpect(status().isPayloadTooLarge())
                    .andExpect(jsonPath("$.detail").value(expected.get(path)));
        }
    }

    private MockMultipartFile image(int color) throws Exception {
        var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, color);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return new MockMultipartFile("image", "photo.png", "image/png", bytes.toByteArray());
    }

    private User account(UserRole role) {
        var user = new User(UUID.randomUUID() + "@example.test", "unused-test-hash", "Người kiểm thử");
        ReflectionTestUtils.setField(user, "role", role);
        return users.saveAndFlush(user);
    }

    private String bearer(User user) {
        return "Bearer " + tokens.issue(user.getId(), user.getTokenVersion()).value();
    }

    private MockHttpSession session(User user) {
        var principal = new UserPrincipal(user);
        principal.eraseCredentials();
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        return session;
    }
}
