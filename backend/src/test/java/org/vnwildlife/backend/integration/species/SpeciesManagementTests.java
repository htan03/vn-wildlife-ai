package org.vnwildlife.backend.integration.species;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.controller.SpeciesExceptionHandler;
import org.springframework.dao.DataIntegrityViolationException;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.species.service.SpeciesImageStorage;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.*;
import org.vnwildlife.backend.user.repository.UserRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import javax.sql.DataSource;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.*;
import java.sql.Connection;
import java.time.Instant;
import java.util.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// URL và driver được ghi đè ngay khi tạo context; tất cả SQL chỉ chạy trên H2 trong bộ nhớ.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:species_tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=validate", "spring.sql.init.mode=always",
        "spring.sql.init.schema-locations=classpath:db/manual/schema.sql",
        "spring.sql.init.encoding=UTF-8",
        "spring.jpa.show-sql=false", "spring.jpa.open-in-view=false", "logging.level.org.hibernate.SQL=WARN"
})
class SpeciesManagementTests {
    @TempDir
    static Path imageDirectory;

    @DynamicPropertySource
    static void imageProperties(DynamicPropertyRegistry registry) {
        registry.add("app.species.cover-directory", () -> imageDirectory.toString());
    }

    @Autowired WebApplicationContext context;
    @Autowired SpeciesRepository repository;
    @Autowired DataSource dataSource;
    @MockitoBean UserRepository userRepository;
    @MockitoSpyBean SpeciesImageStorage coverStorage;
    private final JsonMapper json = JsonMapper.builder().build();
    private MockMvc mvc;
    private User admin;
    private User regular;
    private MockHttpSession adminSession;

    @BeforeEach
    void setUp() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL().startsWith("jdbc:h2:mem:species_tests"));
        }
        repository.deleteAll();
        repository.flush();
        mvc = MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        admin = account(UserRole.ADMIN);
        regular = account(UserRole.USER);
        when(userRepository.findById(admin.getId())).thenReturn(Optional.of(admin));
        when(userRepository.findById(regular.getId())).thenReturn(Optional.of(regular));
        adminSession = sessionFor(admin);
    }

    @Test
    void protectsEveryAdminOperationAndRequiresCsrf() throws Exception {
        String id = create("Quyền quản trị").get("id").asText();
        for (var builder : List.of(get("/api/admin/species"), get("/api/admin/species/" + id),
                post("/api/admin/species").contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"Thử\"}"),
                put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"Thử\"}"),
                patch("/api/admin/species/" + id + "/active").contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}"),
                multipart("/api/admin/species/" + id + "/cover-image").file(pngFile()))) {
            mvc.perform(withCsrf(builder, sessionFor(regular))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/api/admin/species")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/species").session(adminSession)
                .contentType(MediaType.APPLICATION_JSON).content("{\"displayName\":\"Thử\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/species/" + id).session(adminSession)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(delete("/api/admin/species/" + id), adminSession)).andExpect(status().isMethodNotAllowed());
        for (String url : List.of("/admin/species", "/admin/species/new", "/admin/species/" + id,
                "/admin/species/" + id + "/edit")) {
            mvc.perform(get(url).accept(MediaType.TEXT_HTML)).andExpect(status().is3xxRedirection());
            mvc.perform(get(url).session(sessionFor(regular))).andExpect(status().isForbidden());
        }
        admin.changeStatus(UserStatus.BLOCKED);
        mvc.perform(get("/api/admin/species").session(adminSession)).andExpect(status().isUnauthorized());
    }

    @Test
    void allowsFlutterWebToReadPublicWikiAndCoverFromConfiguredOrigins() throws Exception {
        String origin = "http://localhost:53535";
        JsonNode species = create("Bài Wiki công khai");
        for (String path : List.of("/api/species", "/api/species/" + species.get("id").asText())) {
            mvc.perform(get(path).header("Origin", origin)).andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", origin))
                    .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        }
        mvc.perform(options("/media/species/cover.png").header("Origin", origin)
                        .header("Access-Control-Request-Method", "GET")).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(options("/api/species").header("Origin", origin).header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/species").header("Origin", "https://untrusted.example")).andExpect(status().isForbidden());
    }

    @Test
    void createsMinimalWikiWithUnknownDefaultsAndStructuredLists() throws Exception {
        JsonNode data = create("  Mục Wiki đang bổ sung  ");
        assertEquals("Mục Wiki đang bổ sung", data.get("displayName").asText());
        for (String field : List.of("modelClassCode", "scientificName", "descriptionHtml", "summary", "coverImageUrl",
                "conservationSource", "dangerDescription", "safetyAdvice")) {
            assertTrue(data.get(field).isNull(), field);
        }
        for (String field : List.of("localNames", "referenceSources", "hazardTags")) assertEquals(0, data.get(field).size());
        assertEquals("UNKNOWN", data.get("conservationStatus").asText());
        assertEquals("UNKNOWN", data.get("animalGroup").asText());
        assertFalse(data.has("venomousStatus"));
        assertFalse(data.has("conservationYear"));
        assertEquals("UNKNOWN", data.get("dangerStatus").asText());
        assertEquals("ADMIN_ONLY", data.get("locationVisibility").asText());
        assertTrue(data.get("active").asBoolean());
        assertFalse(data.has("coverImageKey"));
        assertFalse(data.has("confidence"));
        assertFalse(data.has("classIndex"));
        assertNotNull(Instant.parse(data.get("createdAt").asText()));
        mvc.perform(get("/api/species/" + data.get("id").asText())).andExpect(status().isOk());
        mvc.perform(get("/api/species/recognition-catalog")).andExpect(content().json("[]"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}", "{\"displayName\":\"  \"}", "{\"displayName\":\"Tên\",\"conservationStatus\":\"INVALID\"}",
            "{\"displayName\":\"Tên\",\"venomousStatus\":\"YES\"}",
            "{\"displayName\":\"Tên\",\"hazardTags\":[\"OTHER\"]}",
            "{\"displayName\":\"Tên\",\"localNames\":[null]}",
            "{\"displayName\":\"Tên\",\"referenceSources\":[\"javascript:alert(1)\"]}",
            "{\"displayName\":\"Tên\",\"referenceSources\":[\"https://user:pass@example.com/\"]}",
            "{\"displayName\":\"Tên\",\"conservationYear\":2025}",
            "{\"displayName\":\"Tên\",\"locationVisibility\":\"HIDDEN\"}"
    })
    void rejectsInvalidContent(String body) throws Exception {
        mvc.perform(withCsrf(post("/api/admin/species").contentType(MediaType.APPLICATION_JSON).content(body), adminSession))
                .andExpect(status().isBadRequest());
        assertEquals(0, repository.count());
    }

    @Test
    void enforcesFieldLengthsAndRejectsServerManagedFields() throws Exception {
        for (var entry : Map.of("displayName", "x".repeat(151), "summary", "x".repeat(501),
                "descriptionHtml", "x".repeat(100001)).entrySet()) {
            Map<String, Object> body = new HashMap<>(Map.of("displayName", "Tên"));
            body.put(entry.getKey(), entry.getValue());
            mvc.perform(withCsrf(post("/api/admin/species").contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(body)), adminSession)).andExpect(status().isBadRequest());
        }
        for (String name : List.of("modelClassCode", "id", "coverImageKey", "createdAt", "updatedAt", "confidence")) {
            mvc.perform(withCsrf(post("/api/admin/species").contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("displayName", "Tên", name, "forbidden"))), adminSession))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void updatesListsAndTimestampsWithoutChangingModelCode() throws Exception {
        seed();
        String id = repository.findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc().getFirst().getId().toString();
        JsonNode before = detail(id);
        Map<String, Object> body = new HashMap<>(Map.of("displayName", "Tên đã chỉnh",
                "localNames", List.of("Tên gọi thứ nhất", "Tên gọi thứ hai"),
                "referenceSources", List.of("https://example.com/reference"), "hazardTags", List.of("BITE")));
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.modelClassCode").value(before.get("modelClassCode").asText()))
                .andExpect(jsonPath("$.localNames.length()").value(2));
        JsonNode after = detail(id);
        assertEquals(before.get("createdAt"), after.get("createdAt"));
        assertTrue(Instant.parse(after.get("updatedAt").asText()).isAfter(Instant.parse(before.get("updatedAt").asText())));
        body.put("modelClassCode", "changed");
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), adminSession)).andExpect(status().isBadRequest());
        assertEquals(after, detail(id));
        body.remove("modelClassCode");
        body.put("localNames", List.of("Chỉ đổi danh sách"));
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), adminSession)).andExpect(status().isOk());
        assertNotEquals(after.get("updatedAt"), detail(id).get("updatedAt"));
    }

    @Test
    void seedIsRepeatablePreservesEditsAndUniqueModelCodes() throws Exception {
        seed();
        var catalog = repository.findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc();
        assertEquals(15, catalog.size());
        Map<String, UUID> ids = new HashMap<>();
        catalog.forEach(item -> ids.put(item.getModelClassCode(), item.getId()));
        UUID id = ids.get("Ran_Cap_Nia");
        try (Connection connection = dataSource.getConnection(); var update = connection.prepareStatement(
                "update species set display_name=?, summary=?, active=false where id=?")) {
            update.setString(1, "Tên admin đã sửa");
            update.setString(2, "Nội dung admin đã nhập");
            update.setObject(3, id);
            update.executeUpdate();
        }
        seed();
        assertEquals(15, repository.count());
        Species edited = repository.findById(id).orElseThrow();
        assertEquals("Tên admin đã sửa", edited.getDisplayName());
        assertEquals("Nội dung admin đã nhập", edited.getSummary());
        assertFalse(edited.isActive());
        for (Species item : repository.findAll()) assertEquals(ids.get(item.getModelClassCode()), item.getId());
        try (Connection connection = dataSource.getConnection(); var duplicate = connection.prepareStatement(
                "insert into species(id, display_name, model_class_code, active, conservation_status,"
                        + " danger_status, location_visibility, created_at, updated_at) values"
                        + " (?, 'Tên trùng', 'Ran_Cap_Nia', true, 'UNKNOWN','UNKNOWN','ADMIN_ONLY',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)")) {
            duplicate.setObject(1, UUID.randomUUID());
            assertThrows(java.sql.SQLException.class, duplicate::executeUpdate);
        }
        create("Wiki không có mã thứ nhất");
        create("Wiki không có mã thứ hai");
        assertEquals(17, repository.count());
    }

    @Test
    void searchesEveryNameAndCodeWithLiteralWildcardsAndPaginates() throws Exception {
        seed();
        String id = create("Tên chính kiểm thử", Map.of("localNames", List.of("Tên địa phương", "Tên địa phương khác"),
                "scientificName", "Scientific fixture", "active", false)).get("id").asText();
        for (String keyword : List.of("TÊN CHÍNH", "địa phương", "SCIENTIFIC")) {
            mvc.perform(get("/api/admin/species").session(adminSession).param("keyword", keyword))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                    .andExpect(jsonPath("$.content[0].id").value(id));
        }
        mvc.perform(get("/api/admin/species").session(adminSession).param("keyword", "Ran_Cap_Nia"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/admin/species").session(adminSession).param("keyword", "Ran%"))
                .andExpect(jsonPath("$.totalElements").value(0));
        create("Ký hiệu % _ !");
        mvc.perform(get("/api/admin/species").session(adminSession).param("keyword", "% _ !"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/admin/species").session(adminSession).param("active", "false"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/admin/species").session(adminSession).param("page", "1").param("size", "5"))
                .andExpect(jsonPath("$.number").value(1)).andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.totalElements").value(17));
        mvc.perform(get("/api/admin/species").session(adminSession).param("page", "-1")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/species").session(adminSession).param("size", "101")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/species").session(adminSession).param("active", "invalid")).andExpect(status().isBadRequest());
    }

    @Test
    void inactiveSpeciesDisappearFromAllPublicReadsAndCanBeReactivated() throws Exception {
        seed();
        String id = repository.findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc().getFirst().getId().toString();
        mvc.perform(get("/api/species/recognition-catalog")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(15)).andExpect(jsonPath("$[0].descriptionHtml").doesNotExist())
                .andExpect(jsonPath("$[0].safetyAdvice").isEmpty())
                .andExpect(jsonPath("$[0].conservationSource").isEmpty()).andExpect(jsonPath("$[0].updatedAt").exists());
        changeActive(id, false);
        mvc.perform(get("/api/species/" + id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/species").param("active", "false")).andExpect(jsonPath("$.totalElements").value(14));
        mvc.perform(get("/api/species/recognition-catalog")).andExpect(jsonPath("$.length()").value(14));
        mvc.perform(get("/api/admin/species/" + id).session(adminSession)).andExpect(status().isOk());
        changeActive(id, true);
        mvc.perform(get("/api/species/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.locationVisibility").value("ADMIN_ONLY"));
        mvc.perform(get("/api/species/recognition-catalog")).andExpect(jsonPath("$.length()").value(15));
        mvc.perform(withCsrf(patch("/api/admin/species/" + id + "/active")
                .contentType(MediaType.APPLICATION_JSON).content("{}"), adminSession)).andExpect(status().isBadRequest());
    }

    @Test
    void sanitizesDangerousHtmlAndRetainsAllowedFormattingAcrossEdits() throws Exception {
        String allowed = "<h2>Tiêu đề</h2><p><strong>Đậm</strong><br /><em>Nghiêng</em></p>"
                + "<h3>Mục nhỏ</h3><ul><li>Một</li></ul><ol><li>Hai</li></ol><blockquote>Trích</blockquote>"
                + "<p><a href=\"https://example.com\">Nguồn</a></p>";
        String dangerous = allowed + "<script>alert(1)</script><iframe src=\"https://example.com\"></iframe>"
                + "<p style=\"color:red\" onclick=\"alert(1)\">Đoạn</p>"
                + "<a href=\"javascript:alert(1)\">Link xấu</a><img src=\"data:image/png;base64,AAAA\">";
        JsonNode created = create("HTML kiểm thử", Map.of("descriptionHtml", dangerous));
        String clean = created.get("descriptionHtml").asText();
        for (String forbidden : List.of("<script", "<iframe", "onclick", "style=", "javascript:", "<img", "base64")) {
            assertFalse(clean.contains(forbidden), forbidden);
        }
        for (String tag : List.of("<h2>", "<h3>", "<strong>", "<em>", "<ul>", "<ol>", "<li>", "<blockquote>",
                "href=\"https://example.com\"")) assertTrue(clean.contains(tag), tag);
        String id = created.get("id").asText();
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("displayName", "HTML kiểm thử", "descriptionHtml", clean))), adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.descriptionHtml").value(clean));
        mvc.perform(get("/admin/species/" + id).session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("<h2>Tiêu đề</h2>")))
                .andExpect(content().string(not(containsString("onclick=\"alert(1)\""))));
    }

    @Test
    void handlesNotFoundAndInvalidIds() throws Exception {
        String id = UUID.randomUUID().toString();
        mvc.perform(get("/api/admin/species/" + id).session(adminSession)).andExpect(status().isNotFound());
        mvc.perform(get("/api/species/" + id)).andExpect(status().isNotFound());
        mvc.perform(get("/api/species/not-a-uuid")).andExpect(status().isBadRequest());
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"displayName\":\"Tên\"}"), adminSession)).andExpect(status().isNotFound());
        mvc.perform(withCsrf(patch("/api/admin/species/" + id + "/active").contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}"), adminSession)).andExpect(status().isNotFound());
        mvc.perform(withCsrf(multipart("/api/admin/species/" + id + "/cover-image").file(pngFile()), adminSession))
                .andExpect(status().isNotFound());
    }

    @Test
    void validatesUploadsAndServesOnlyVisibleCovers() throws Exception {
        String id = create("Ảnh kiểm thử").get("id").asText();
        for (MockMultipartFile bad : List.of(
                new MockMultipartFile("file", "fake.jpg", "image/jpeg", "<script>not an image</script>".getBytes()),
                new MockMultipartFile("file", "empty.png", "image/png", new byte[0]),
                new MockMultipartFile("file", "bad.svg", "image/svg+xml", "<svg></svg>".getBytes()))) {
            mvc.perform(withCsrf(multipart("/api/admin/species/" + id + "/cover-image").file(bad), adminSession))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(withCsrf(multipart("/api/admin/species/" + id + "/cover-image")
                        .file(new MockMultipartFile("file", "big.png", "image/png", new byte[5 * 1024 * 1024 + 1])), adminSession))
                .andExpect(status().isPayloadTooLarge());
        mvc.perform(withCsrf(multipart("/api/admin/species/" + id + "/cover-image"), adminSession))
                .andExpect(status().isBadRequest());
        JsonNode saved = json.readTree(mvc.perform(withCsrf(multipart("/api/admin/species/" + id + "/cover-image")
                        .file(pngFile()), adminSession)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String url = saved.get("coverImageUrl").asText();
        assertTrue(url.matches("/media/species/[0-9a-f-]{36}\\.png"));
        assertFalse(saved.toString().contains(imageDirectory.toString()));
        mvc.perform(get(url)).andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        changeActive(id, false);
        mvc.perform(get(url)).andExpect(status().isNotFound());
        mvc.perform(get(url).session(adminSession)).andExpect(status().isOk());
        JsonNode replacement = json.readTree(mvc.perform(withCsrf(multipart("/api/admin/species/" + id + "/cover-image")
                        .file(pngFile()), adminSession)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertNotEquals(url, replacement.get("coverImageUrl").asText());
        assertFalse(Files.exists(imageDirectory.resolve(url.substring(url.lastIndexOf('/') + 1))));
        mvc.perform(get(url).session(adminSession)).andExpect(status().isNotFound());
    }

    @Test
    void revalidatesCoverBeforeReadingStorageAndRejectsStaleAccess() throws Exception {
        String id = create("Ảnh kiểm tra cache").get("id").asText();
        String uploadUrl = "/api/admin/species/" + id + "/cover-image";
        String cover = uploadCoverAndReadUrl(uploadUrl);
        var first = mvc.perform(get(cover))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, allOf(containsString("private"), containsString("no-cache"))))
                .andReturn().getResponse();
        String etag = first.getHeader(HttpHeaders.ETAG);
        assertNotNull(etag);

        clearInvocations(coverStorage);
        for (String validator : List.of(etag, "\"different\", W/" + etag)) {
            mvc.perform(get(cover).header(HttpHeaders.IF_NONE_MATCH, validator))
                    .andExpect(status().isNotModified())
                    .andExpect(header().string(HttpHeaders.ETAG, etag))
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, allOf(containsString("private"), containsString("no-cache"))))
                    .andExpect(content().string(""));
        }
        verify(coverStorage, never()).load(anyString());
        mvc.perform(get(cover).header(HttpHeaders.IF_NONE_MATCH, "\"wrong\""))
                .andExpect(status().isOk())
                .andExpect(content().bytes(first.getContentAsByteArray()));

        changeActive(id, false);
        clearInvocations(coverStorage);
        mvc.perform(get(cover).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotFound());
        mvc.perform(get(cover).session(sessionFor(regular)).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotFound());
        mvc.perform(get(cover).session(adminSession).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotModified());
        verify(coverStorage, never()).load(anyString());

        String replacement = uploadCoverAndReadUrl(uploadUrl);
        assertNotEquals(cover, replacement);
        assertFalse(Files.exists(imageDirectory.resolve(cover.substring(cover.lastIndexOf('/') + 1))));
        mvc.perform(get(cover).session(adminSession).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isNotFound());
        mvc.perform(get(replacement).session(adminSession).header(HttpHeaders.IF_NONE_MATCH, etag))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ETAG, not(etag)));

        var species = repository.findById(UUID.fromString(id)).orElseThrow();
        String replacementKey = species.getCoverImageKey();
        String replacementTag = mvc.perform(get(replacement).session(adminSession))
                .andExpect(status().isOk()).andReturn().getResponse().getHeader(HttpHeaders.ETAG);
        // Giả lập thao tác xóa đúng vòng đời: bỏ tham chiếu trong DB trước khi dọn ảnh.
        species.replaceCover(null);
        repository.saveAndFlush(species);
        Files.delete(imageDirectory.resolve(replacementKey));
        mvc.perform(get(replacement).session(adminSession).header(HttpHeaders.IF_NONE_MATCH, replacementTag))
                .andExpect(status().isNotFound());
    }

    private String uploadCoverAndReadUrl(String url) throws Exception {
        var response = mvc.perform(withCsrf(multipart(url).file(pngFile()), adminSession))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("coverImageUrl").asText();
    }

    @Test
    void rendersNewPagesWithoutChangingExistingDashboardAndLoadsEditorLocally() throws Exception {
        String id = create("Trang kiểm thử").get("id").asText();
        for (String url : List.of("/admin/species", "/admin/species/new", "/admin/species/" + id,
                "/admin/species/" + id + "/edit")) {
            mvc.perform(get(url).session(adminSession)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("href=\"/admin/species\"")))
                    .andExpect(content().string(containsString("name=\"_csrf\"")))
                    .andExpect(content().string(not(containsString("data-unavailable=\"Danh mục động vật\""))));
        }
        mvc.perform(get("/admin/species/" + id).session(adminSession)).andExpect(content().string(
                allOf(containsString("Chưa chuẩn hóa"), not(containsString("Không có độc")), not(containsString(">An toàn<")))));
        mvc.perform(get("/js/vendor/quill-2.0.3/quill.js")).andExpect(status().isOk());
        mvc.perform(get("/css/vendor/quill-2.0.3/quill.snow.css")).andExpect(status().isOk());
        mvc.perform(get("/js/admin-species.js")).andExpect(status().isOk());
        mvc.perform(get("/admin/dashboard").session(adminSession)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"MAMMAL", "BIRD", "REPTILE", "AMPHIBIAN", "FISH", "INSECT", "OTHER", "UNKNOWN"})
    void persistsAnimalGroupInCreateUpdateAndReadResponses(String group) throws Exception {
        // Mỗi giá trị enum phải đi qua JSON -> DTO -> JPA -> database -> DTO mà không đổi tên.
        JsonNode created = create("Mục phân nhóm", Map.of("animalGroup", group));
        String id = created.get("id").asText();
        assertEquals(group, created.get("animalGroup").asText());
        assertEquals(group, detail(id).get("animalGroup").asText());
        mvc.perform(get("/api/species/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.animalGroup").value(group));
        mvc.perform(get("/api/species").param("animalGroup", group))
                .andExpect(jsonPath("$.content[0].animalGroup").value(group));
        String updatedGroup = group.equals("BIRD") ? "MAMMAL" : "BIRD";
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("displayName", "Tên sau sửa", "animalGroup", updatedGroup))),
                        adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.animalGroup").value(updatedGroup));
        assertEquals(updatedGroup, detail(id).get("animalGroup").asText());
        assertEquals(created.get("modelClassCode"), detail(id).get("modelClassCode"));
    }

    @Test
    void combinesAnimalGroupWithSearchActiveAndPagination() throws Exception {
        create("Nhóm thử A", Map.of("animalGroup", "BIRD"));
        create("Nhóm thử B", Map.of("animalGroup", "BIRD"));
        create("Nhóm thử C", Map.of("animalGroup", "BIRD", "active", false));
        create("Nhóm thử D", Map.of("animalGroup", "MAMMAL"));
        create("Chưa phân nhóm");
        mvc.perform(get("/api/admin/species").session(adminSession).param("animalGroup", "BIRD")
                        .param("keyword", "Nhóm thử").param("active", "true").param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].animalGroup").value("BIRD"));
        mvc.perform(get("/api/admin/species").session(adminSession).param("animalGroup", "BIRD").param("active", "false"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/species").param("animalGroup", "BIRD").param("active", "false"))
                .andExpect(jsonPath("$.totalElements").value(2));
        mvc.perform(get("/api/admin/species").session(adminSession).param("animalGroup", "UNKNOWN"))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get("/api/species").param("animalGroup", "FISH"))
                .andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get("/api/admin/species").session(adminSession)).andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void rejectsInvalidAnimalGroupsAndDefaultsNullToUnknown() throws Exception {
        for (String body : List.of("{\"displayName\":\"Tên\",\"animalGroup\":\"INVALID\"}",
                "{\"displayName\":\"Tên\",\"animalGroup\":\"bird\"}")) {
            mvc.perform(withCsrf(post("/api/admin/species").contentType(MediaType.APPLICATION_JSON).content(body),
                    adminSession)).andExpect(status().isBadRequest());
        }
        String id = create("Nhóm hợp lệ", Map.of("animalGroup", "BIRD")).get("id").asText();
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Tên\",\"animalGroup\":\"INVALID\"}"), adminSession))
                .andExpect(status().isBadRequest());
        assertEquals("BIRD", detail(id).get("animalGroup").asText());
        for (String endpoint : List.of("/api/admin/species", "/api/species")) {
            mvc.perform(get(endpoint).session(adminSession).param("animalGroup", "INVALID"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(withCsrf(post("/api/admin/species").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Nhóm null\",\"animalGroup\":null}"), adminSession))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.animalGroup").value("UNKNOWN"));
    }

    @Test
    void changesAnimalGroupWithoutAffectingModelMappingAndRendersControls() throws Exception {
        seed();
        String id = repository.findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc()
                .getFirst().getId().toString();
        String modelCode = detail(id).get("modelClassCode").asText();
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Tên được sửa\",\"animalGroup\":\"OTHER\"}"), adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.modelClassCode").value(modelCode));
        mvc.perform(get("/api/species/recognition-catalog"))
                .andExpect(jsonPath("$[0].animalGroup").value("OTHER"))
                .andExpect(jsonPath("$[0].modelClassCode").value(modelCode));
        // Chạy seed lần nữa không được ghi đè nhóm admin đã chọn.
        seed();
        assertEquals("OTHER", detail(id).get("animalGroup").asText());
        assertEquals(15, repository.count());
        mvc.perform(get("/admin/species/new").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"animalGroup\"")))
                .andExpect(content().string(containsString("value=\"MAMMAL\"")));
        mvc.perform(get("/admin/species/" + id + "/edit").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"animalGroup\"")));
        mvc.perform(get("/admin/species").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"speciesAnimalGroup\"")));
        mvc.perform(get("/admin/species/" + id).session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("<dd>Nhóm khác</dd>")));
    }

    @Test
    void upgradeMigratesVenomTagsPreservesExistingRowsAndIsRepeatable() throws Exception {
        // Dùng một database H2 khác để mô phỏng bảng trước migration, không thay schema của context test.
        try (Connection connection = java.sql.DriverManager.getConnection(
                "jdbc:h2:mem:animal_group_migration;MODE=PostgreSQL", "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("create table species(id uuid primary key, model_class_code varchar(100),"
                    + " display_name varchar(150), venomous_status varchar(20), conservation_year integer)");
            statement.execute("create table species_hazard_tags(species_id uuid references species(id),"
                    + " hazard_tag varchar(30), primary key(species_id, hazard_tag))");
            statement.execute("insert into species values"
                    + " ('7341628a-51f3-4a18-8bc2-000000000001', 'Exact_Model_Code', 'Existing name', 'YES', 2025),"
                    + " ('7341628a-51f3-4a18-8bc2-000000000002', 'Second_Code', 'Existing venom tag', 'YES', null),"
                    + " ('7341628a-51f3-4a18-8bc2-000000000003', null, 'No venom', 'NO', null),"
                    + " ('7341628a-51f3-4a18-8bc2-000000000004', null, 'Unknown venom', 'UNKNOWN', null)");
            statement.execute("insert into species_hazard_tags values"
                    + " ('7341628a-51f3-4a18-8bc2-000000000001', 'BITE'),"
                    + " ('7341628a-51f3-4a18-8bc2-000000000002', 'VENOM'),"
                    + " ('7341628a-51f3-4a18-8bc2-000000000004', 'SCRATCH')");
            var script = new org.springframework.core.io.support.EncodedResource(
                    new ClassPathResource("db/manual/003_species_upgrade.sql"), java.nio.charset.StandardCharsets.UTF_8);
            ScriptUtils.executeSqlScript(connection, script);
            try (var result = statement.executeQuery("select * from species where model_class_code = 'Exact_Model_Code'")) {
                assertTrue(result.next());
                assertEquals("UNKNOWN", result.getString("animal_group"));
                assertEquals("Exact_Model_Code", result.getString("model_class_code"));
                assertEquals("Existing name", result.getString("display_name"));
                assertEquals(UUID.fromString("7341628a-51f3-4a18-8bc2-000000000001"), result.getObject("id"));
            }
            // Mỗi YES chỉ tạo một VENOM; NO/UNKNOWN không tự sinh tag, các tag khác giữ nguyên.
            try (var result = statement.executeQuery("select count(*) from species_hazard_tags where hazard_tag = 'VENOM'")) {
                assertTrue(result.next());
                assertEquals(2, result.getInt(1));
            }
            assertThrows(java.sql.SQLException.class, () -> statement.executeQuery("select venomous_status from species"));
            assertThrows(java.sql.SQLException.class, () -> statement.executeQuery("select conservation_year from species"));
            statement.execute("update species set animal_group = 'BIRD'");
            ScriptUtils.executeSqlScript(connection, script);
            try (var result = statement.executeQuery("select animal_group from species")) {
                assertTrue(result.next());
                assertEquals("BIRD", result.getString(1));
            }
            try (var result = statement.executeQuery("select count(*) from species_hazard_tags")) {
                assertTrue(result.next());
                assertEquals(4, result.getInt(1));
            }
            assertThrows(java.sql.SQLException.class,
                    () -> statement.execute("update species set animal_group = 'INVALID'"));
        }
    }

    @Test
    void storesHazardTagsAcrossAdminPublicAndRecognitionResponsesWithoutRemovedFields() throws Exception {
        seed();
        String id = repository.findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc()
                .getFirst().getId().toString();
        String modelCode = detail(id).get("modelClassCode").asText();
        // Tag là dữ liệu nghiệp vụ do admin nhập, không tạo hoặc thay đổi nhãn nhận diện của mô hình.
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("displayName", "Tên kiểm thử tag",
                                "hazardTags", List.of("VENOM", "BITE", "SCRATCH")))), adminSession))
                .andExpect(status().isOk());
        for (String endpoint : List.of("/api/admin/species/" + id, "/api/species/" + id,
                "/api/species/recognition-catalog")) {
            var result = mvc.perform(get(endpoint).session(adminSession)).andExpect(status().isOk()).andReturn();
            JsonNode data = json.readTree(result.getResponse().getContentAsString());
            if (data.isArray()) data = data.get(0);
            assertEquals(modelCode, data.get("modelClassCode").asText());
            assertFalse(data.has("venomousStatus"));
            assertFalse(data.has("conservationYear"));
            Set<String> tags = new HashSet<>();
            data.get("hazardTags").forEach(tag -> tags.add(tag.asText()));
            assertEquals(Set.of("VENOM", "BITE", "SCRATCH"), tags);
        }
        for (String removed : List.of("venomousStatus", "conservationYear")) {
            mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                            .content(json.writeValueAsString(Map.of("displayName", "Tên", removed, "unused"))), adminSession))
                    .andExpect(status().isBadRequest());
        }
        // Form và trang chi tiết chỉ còn tag nọc độc, không hiển thị hai trường đã bỏ.
        for (String page : List.of("/admin/species/new", "/admin/species/" + id + "/edit", "/admin/species/" + id)) {
            mvc.perform(get(page).session(adminSession)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("venomousStatus"))))
                    .andExpect(content().string(not(containsString("conservationYear"))))
                    .andExpect(content().string(containsString("Nọc độc")));
        }
        mvc.perform(withCsrf(put("/api/admin/species/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Bỏ tag\",\"hazardTags\":[]}"), adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.hazardTags.length()").value(0));
        JsonNode created = create("Tạo loài có tag", Map.of("hazardTags", List.of("VENOM")));
        assertEquals("VENOM", detail(created.get("id").asText()).get("hazardTags").get(0).asText());
    }

    @Test
    void rendersFilteredPaginatedListInHtmlWithoutFetchingListApi() throws Exception {
        create("SSR <b>Tên A</b>", Map.of("animalGroup", "BIRD"));
        create("SSR Tên B", Map.of("animalGroup", "BIRD"));
        create("SSR Ẩn", Map.of("animalGroup", "BIRD", "active", false));
        create("SSR Nhóm khác", Map.of("animalGroup", "MAMMAL"));
        mvc.perform(get("/admin/species").session(adminSession).param("keyword", "SSR")
                        .param("animalGroup", "BIRD").param("active", "true").param("size", "1"))
                .andExpect(status().isOk()).andExpect(model().attributeExists("speciesPage"))
                .andExpect(content().string(containsString("SSR &lt;b&gt;Tên A&lt;/b&gt;")))
                .andExpect(content().string(not(containsString("SSR Tên B"))))
                .andExpect(content().string(not(containsString("data-species-rows"))))
                .andExpect(content().string(containsString("Trang 1 / 2")))
                .andExpect(content().string(containsString("animalGroup=BIRD")));
        mvc.perform(get("/admin/species").session(adminSession).param("keyword", "SSR")
                        .param("animalGroup", "BIRD").param("active", "true").param("size", "1").param("page", "1"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("SSR Tên B")))
                .andExpect(content().string(containsString("Trang 2 / 2")));
        mvc.perform(get("/admin/species").session(adminSession).param("page", "99"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Trang 1 / 1")));
    }

    @Test
    void rendersEditValuesAndCheckboxesDirectlyFromModel() throws Exception {
        String id = create("Tên form SSR", Map.of("animalGroup", "BIRD", "localNames", List.of("Tên một", "Tên hai"),
                "descriptionHtml", "<h2>Bài hiện tại</h2>", "hazardTags", List.of("VENOM"))).get("id").asText();
        mvc.perform(get("/admin/species/" + id + "/edit").session(adminSession))
                .andExpect(status().isOk()).andExpect(model().attributeExists("speciesForm"))
                .andExpect(result -> {
                    // th:field escape cả ký tự tiếng Việt; giải mã để kiểm tra giá trị người dùng thực sự nhìn thấy.
                    String html = org.springframework.web.util.HtmlUtils.htmlUnescape(result.getResponse().getContentAsString());
                    assertTrue(html.contains("value=\"Tên form SSR\""));
                    assertTrue(html.contains("Tên một\nTên hai"));
                    assertTrue(html.contains("<h2>Bài hiện tại</h2>"));
                })
                .andExpect(content().string(containsString("enctype=\"multipart/form-data\"")))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
    }

    @Test
    void createsThroughMultipartFormAndRedirectsWithSavedImage() throws Exception {
        var result = mvc.perform(withCsrf(multipart("/admin/species")
                        .file(new MockMultipartFile("coverImage", "cover.png", "image/png", pngFile().getBytes()))
                        .param("displayName", "Tạo bằng MVC").param("animalGroup", "BIRD")
                        .param("localNames", "Tên một\n\nTên hai")
                        .param("referenceSources", "https://example.com/one\nhttps://example.com/two")
                        .param("descriptionHtml", "<h2>Bài Wiki</h2><script>alert(1)</script>")
                        .param("hazardTags", "BITE", "VENOM"), adminSession))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("successMessage"))
                .andReturn();
        assertEquals(1, repository.count());
        String id = repository.findAll().getFirst().getId().toString();
        assertEquals("/admin/species/" + id, result.getResponse().getRedirectedUrl());
        JsonNode data = detail(id);
        assertEquals(2, data.get("localNames").size());
        assertEquals(2, data.get("referenceSources").size());
        assertEquals(2, data.get("hazardTags").size());
        assertFalse(data.get("descriptionHtml").asText().contains("<script"));
        assertFalse(data.get("coverImageUrl").isNull());
    }

    @Test
    void redisplaysInvalidFormWithoutLosingEnteredValuesOrSaving() throws Exception {
        mvc.perform(withCsrf(post("/admin/species").param("displayName", " ")
                        .param("summary", "Nội dung cần giữ").param("localNames", "Tên một\nTên hai")
                        .param("descriptionHtml", "<h2>Giữ bài</h2>"), adminSession))
                .andExpect(status().isOk()).andExpect(view().name("admin/species/form"))
                .andExpect(model().attributeHasFieldErrors("speciesForm", "displayName"))
                .andExpect(content().string(containsString("Nội dung cần giữ")))
                .andExpect(result -> assertTrue(org.springframework.web.util.HtmlUtils.htmlUnescape(
                        result.getResponse().getContentAsString()).contains("<h2>Giữ bài</h2>")));
        mvc.perform(withCsrf(post("/admin/species").param("displayName", "Tên hợp lệ")
                        .param("animalGroup", "INVALID"), adminSession))
                .andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("speciesForm", "animalGroup"));
        mvc.perform(withCsrf(post("/admin/species").param("displayName", "Tên hợp lệ")
                        .param("referenceSources", "javascript:alert(1)"), adminSession))
                .andExpect(status().isOk()).andExpect(model().attributeHasErrors("speciesForm"));
        assertEquals(0, repository.count());
    }

    @Test
    void updatesThroughFormAndProtectsModelCodeAndHandlesUploadFailure() throws Exception {
        seed();
        String id = repository.findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc()
                .getFirst().getId().toString();
        String modelCode = detail(id).get("modelClassCode").asText();
        mvc.perform(withCsrf(post("/admin/species/" + id + "/edit").param("displayName", "Sửa bằng MVC")
                        .param("animalGroup", "OTHER").param("active", "false").param("modelClassCode", "FORBIDDEN")
                        .param("hazardTags", "SCRATCH"), adminSession))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/species/" + id));
        JsonNode data = detail(id);
        assertEquals("Sửa bằng MVC", data.get("displayName").asText());
        assertEquals(modelCode, data.get("modelClassCode").asText());
        assertFalse(data.get("active").asBoolean());
        assertEquals("SCRATCH", data.get("hazardTags").get(0).asText());
        var brokenImage = new MockMultipartFile("coverImage", "bad.png", "image/png", new byte[]{1, 2, 3});
        mvc.perform(withCsrf(multipart("/admin/species").file(brokenImage).param("displayName", "Lưu thông tin trước"), adminSession))
                .andExpect(status().is3xxRedirection()).andExpect(flash().attributeExists("errorMessage"))
                .andExpect(redirectedUrlPattern("/admin/species/*/edit"));
        assertEquals(16, repository.count());
        mvc.perform(withCsrf(post("/admin/species/" + id + "/edit").param("displayName", "Bỏ tag")
                        .param("_hazardTags", "on"), adminSession)).andExpect(status().is3xxRedirection());
        assertEquals(0, detail(id).get("hazardTags").size());
    }

    @Test
    void protectsMvcPostsWithAdminRoleAndCsrfAndReturnsNotFound() throws Exception {
        mvc.perform(post("/admin/species").session(adminSession).param("displayName", "Thiếu CSRF"))
                .andExpect(status().isForbidden());
        mvc.perform(withCsrf(post("/admin/species").param("displayName", "Không đủ quyền"), sessionFor(regular)))
                .andExpect(status().isForbidden());
        mvc.perform(withCsrf(post("/admin/species/" + UUID.randomUUID() + "/edit").param("displayName", "Không tồn tại"), adminSession))
                .andExpect(status().isNotFound());
        assertEquals(0, repository.count());
    }

    // E510: database chặn hai loài trùng mã lớp mô hình, bộ xử lý lỗi đổi thành thông báo 409.
    @Test
    void duplicateModelClassCodeReturnsConflict() {
        Species first = new Species("Loài thứ nhất"), second = new Species("Loài thứ hai");
        ReflectionTestUtils.setField(first, "modelClassCode", "Te_Te_Java");
        ReflectionTestUtils.setField(second, "modelClassCode", "Te_Te_Java");
        repository.saveAndFlush(first);

        var error = assertThrows(DataIntegrityViolationException.class, () -> repository.saveAndFlush(second));
        var problem = new SpeciesExceptionHandler().handleConflict(error);
        assertEquals(409, problem.getStatus());
        assertEquals("Dữ liệu xung đột; mã lớp mô hình phải duy nhất", problem.getDetail());
    }

    private void seed() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(connection, new org.springframework.core.io.support.EncodedResource(
                    new ClassPathResource("db/manual/schema.sql"), java.nio.charset.StandardCharsets.UTF_8));
            ScriptUtils.executeSqlScript(connection, new org.springframework.core.io.support.EncodedResource(
                    new ClassPathResource("db/manual/002_species_seed.sql"), java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private JsonNode create(String name) throws Exception {
        return create(name, Map.of());
    }

    private JsonNode create(String name, Map<String, Object> extra) throws Exception {
        Map<String, Object> body = new HashMap<>(extra);
        body.put("displayName", name);
        return json.readTree(mvc.perform(withCsrf(post("/api/admin/species")
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)), adminSession))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }

    private JsonNode detail(String id) throws Exception {
        return json.readTree(mvc.perform(get("/api/admin/species/" + id).session(adminSession))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private void changeActive(String id, boolean active) throws Exception {
        mvc.perform(withCsrf(patch("/api/admin/species/" + id + "/active").contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":" + active + "}"), adminSession)).andExpect(status().isOk());
    }

    private User account(UserRole role) {
        User user = new User(UUID.randomUUID() + "@example.test", "unused-test-hash", "Test");
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(user, "role", role);
        return user;
    }

    private MockHttpSession sessionFor(User user) {
        UserPrincipal principal = new UserPrincipal(user);
        principal.eraseCredentials();
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security);
        return session;
    }

    private RequestBuilder withCsrf(AbstractMockHttpServletRequestBuilder<?> builder, MockHttpSession session) throws Exception {
        var result = mvc.perform(get("/admin/login").session(session)).andExpect(status().isOk()).andReturn();
        CsrfToken csrf = (CsrfToken) result.getRequest().getAttribute(CsrfToken.class.getName());
        return builder.session(session).header(csrf.getHeaderName(), csrf.getToken());
    }

    private MockMultipartFile pngFile() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "png", bytes);
        return new MockMultipartFile("file", "../../ignored-name.jpg", "image/png", bytes.toByteArray());
    }
}
