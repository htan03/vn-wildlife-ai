package org.vnwildlife.backend.integration.submission;

import jakarta.servlet.Filter;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.auth.service.JwtTokenService;
import org.vnwildlife.backend.notification.enums.NotificationType;
import org.vnwildlife.backend.notification.repository.NotificationRepository;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.submission.dto.*;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.submission.repository.*;
import org.vnwildlife.backend.submission.service.*;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.*;
import org.vnwildlife.backend.user.repository.UserRepository;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import javax.imageio.ImageIO;
import javax.sql.DataSource;
import java.awt.image.BufferedImage;
import java.io.*;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.vnwildlife.backend.diary.repository.DiaryEntryRepository;

// Toàn bộ repository và transaction chạy thật trên H2 riêng, không dùng database/ảnh của người dùng.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:submission_tests;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=always", "spring.sql.init.encoding=UTF-8",
        "spring.sql.init.schema-locations=classpath:db/manual/schema.sql",
        "spring.jpa.open-in-view=false", "spring.jpa.show-sql=false", "logging.level.org.hibernate.SQL=WARN"
})
class SubmissionManagementTests {
    @TempDir static Path imageDirectory;
    @DynamicPropertySource static void images(DynamicPropertyRegistry registry) {
        registry.add("app.submissions.image-directory", () -> imageDirectory.toString());
    }
    @Autowired WebApplicationContext context;
    @Autowired DataSource dataSource;
    @Autowired UserRepository users;
    @Autowired SpeciesRepository species;
    @Autowired SubmissionRepository submissions;
    @Autowired SubmissionService service;
    @Autowired JwtTokenService tokens;
    @Autowired NotificationRepository notifications;
    @MockitoSpyBean DiaryEntryRepository diaryEntries;
    @MockitoSpyBean SubmissionLocationRepository locations;
    @MockitoSpyBean SubmissionImageStorage images;
    private final JsonMapper json = JsonMapper.builder().build();
    private MockMvc mvc;
    private User owner, other, admin;
    private Species predicted;
    private MockHttpSession ownerSession, otherSession, adminSession;
    private byte[] imageBytes;

    @BeforeEach void setUp() throws Exception {
        try (var connection = dataSource.getConnection()) {
            assertTrue(connection.getMetaData().getURL().startsWith("jdbc:h2:mem:submission_tests"));
        }
        // Thông báo tham chiếu tới đóng góp và người dùng nên phải xóa trước.
        diaryEntries.deleteAll(); notifications.deleteAll(); locations.deleteAll(); submissions.deleteAll(); users.deleteAll(); species.deleteAll();
        try (var files = Files.list(imageDirectory)) { for (Path path : files.toList()) Files.delete(path); }
        owner = account("owner@example.test", UserRole.USER);
        other = account("other@example.test", UserRole.USER);
        admin = account("admin@example.test", UserRole.ADMIN);
        predicted = new Species("Loài AI dự đoán");
        ReflectionTestUtils.setField(predicted, "modelClassCode", "Exact_Model_Code");
        predicted = species.saveAndFlush(predicted);
        ownerSession = session(owner); otherSession = session(other); adminSession = session(admin);
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB), "png", output);
        imageBytes = output.toByteArray();
    }

    @Test void acceptsWithAndWithoutGpsAndKeepsPrivateDataOutOfUserResponses() throws Exception {
        Map<String,Object> body = metadata(UUID.randomUUID());
        body.put("location", Map.of("latitude", new BigDecimal("10.75"), "longitude", new BigDecimal("106.67"),
                "recordedAt", "2025-01-01T00:00:01Z"));
        JsonNode created = send(body, imageBytes, ownerSession, 201);
        assertEquals("PENDING_REVIEW", created.get("status").asText());
        assertTrue(created.get("confirmedSpeciesId").isNull());
        assertEquals("2025-01-01T00:00:00Z", created.get("capturedAt").asText());
        assertTrue(Instant.parse(created.get("submittedAt").asText()).isAfter(Instant.parse(created.get("capturedAt").asText())));
        UUID id = UUID.fromString(created.get("id").asText());
        var location = locations.findById(id).orElseThrow();
        assertEquals(10.75, location.getLatitude()); assertNull(location.getAccuracyMeters());
        assertEquals(Instant.parse("2025-01-01T00:00:01Z"), location.getRecordedAt());
        for (String name : List.of("latitude", "longitude", "accuracyMeters", "location", "imageKey", "imageSha256", "metadataSha256", "user")) {
            assertFalse(created.has(name), name);
        }
        mvc.perform(get(created.get("imageUrl").asText()).header("Authorization", bearer(owner))).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG)).andExpect(header().string("Cache-Control", "private, no-store"));
        JsonNode noGps = send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201);
        assertFalse(locations.existsById(UUID.fromString(noGps.get("id").asText())));
        assertEquals(2, submissions.count()); assertEquals(1, locations.count());
    }

    @Test void rejectsLowConfidenceInvalidSpeciesInvalidMetadataAndFiles() throws Exception {
        Map<String,Object> body = metadata(UUID.randomUUID());
        body.put("confidence", new BigDecimal("0.699999")); send(body, imageBytes, ownerSession, 400);
        body.put("confidence", new BigDecimal("0.70")); body.put("modelClassCode", "unknown"); send(body, imageBytes, ownerSession, 400);
        body.put("modelClassCode", "Exact_Model_Code"); body.put("modelVersion", " "); send(body, imageBytes, ownerSession, 400);
        body.put("modelVersion", "v1"); body.put("location", Map.of("latitude", 91, "longitude", 1, "recordedAt", "2025-01-01T00:00:00Z"));
        send(body, imageBytes, ownerSession, 400);
        body.remove("location"); body.put("userId", other.getId()); send(body, imageBytes, ownerSession, 400);
        body.remove("userId"); send(body, new byte[]{1,2,3}, ownerSession, 400);
        send(body, new byte[(int)SubmissionImageStorage.MAX_BYTES + 1], ownerSession, 413);
        body.put("location", Map.of("latitude", 1, "longitude", 1, "accuracyMeters", new BigDecimal("1E+400"), "recordedAt", "2025-01-01T00:00:00Z"));
        send(body, imageBytes, ownerSession, 400);
        assertEquals(0, submissions.count()); assertEquals(0, fileCount());
        predicted.changeActive(false); species.saveAndFlush(predicted);
        send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 400);
    }

    @Test void replaysNumericAndTimestampEquivalentsAndConflictsOnDifferentContent() throws Exception {
        Map<String,Object> body = metadata(UUID.randomUUID());
        body.put("capturedAt", "2025-01-01T00:00:00.123456789Z");
        body.put("location", Map.of("latitude", new BigDecimal("10.750"), "longitude", new BigDecimal("106.670"),
                "accuracyMeters", new BigDecimal("5.0"), "recordedAt", "2025-01-01T00:00:01.123456789Z"));
        JsonNode first = send(body, imageBytes, ownerSession, 201);
        body.put("confidence", new BigDecimal("0.870"));
        body.put("capturedAt", "2025-01-01T08:00:00.123456789+08:00");
        body.put("location", Map.of("latitude", new BigDecimal("10.75"), "longitude", new BigDecimal("106.67"),
                "accuracyMeters", new BigDecimal("5.00"), "recordedAt", "2025-01-01T00:00:01.123456789Z"));
        assertEquals(first.get("id"), send(body, imageBytes, ownerSession, 200).get("id"));
        assertEquals(1, submissions.count()); assertEquals(1, fileCount());
        byte[] changed = Arrays.copyOf(imageBytes, imageBytes.length + 1); // File gốc khác, ảnh giải mã vẫn giống.
        send(body, changed, ownerSession, 409);
        body.put("confidence", new BigDecimal("0.88")); send(body, imageBytes, ownerSession, 409);
        body.put("confidence", new BigDecimal("0.87")); body.remove("location"); send(body, imageBytes, ownerSession, 409);
        assertEquals(1, submissions.count()); assertEquals(1, fileCount());
        // Cùng hash và client ID vẫn hợp lệ cho tài khoản khác, không unique hash toàn hệ thống.
        send(body, imageBytes, otherSession, 201);
        assertEquals(2, submissions.count());
    }

    @Test void concurrentRetriesUseOneRowAndOnlyKeepWinningFile() throws Exception {
        CyclicBarrier barrier = new CyclicBarrier(2);
        doAnswer(invocation -> {
            String key = (String) invocation.callRealMethod();
            barrier.await(15, TimeUnit.SECONDS);
            return key;
        }).when(images).store(any());
        CreateSubmissionRequest request = new CreateSubmissionRequest(UUID.randomUUID(), Instant.parse("2025-01-01T00:00:00Z"),
                "v1", "Exact_Model_Code", new BigDecimal("0.87"), null);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<SubmissionService.CreationResult> create = () -> service.createWithResult(owner.getId(), request,
                    new MockMultipartFile("image", "test.png", "image/png", imageBytes));
            Future<SubmissionService.CreationResult> left = executor.submit(create), right = executor.submit(create);
            var first = left.get(25, TimeUnit.SECONDS); var second = right.get(25, TimeUnit.SECONDS);
            assertEquals(first.submission().id(), second.submission().id());
            assertNotEquals(first.created(), second.created());
        }
        assertEquals(1, submissions.count()); assertEquals(1, fileCount());
    }

    @Test void rollsBackSubmissionAndCleansNewFileWhenLocationFails() throws Exception {
        doThrow(new org.springframework.dao.DataIntegrityViolationException("forced test failure"))
                .when(locations).saveAndFlush(any());
        Map<String,Object> body = metadata(UUID.randomUUID());
        body.put("location", Map.of("latitude", 1, "longitude", 2, "recordedAt", "2025-01-01T00:00:00Z"));
        send(body, imageBytes, ownerSession, 500);
        assertEquals(0, submissions.count()); assertEquals(0, locations.count()); assertEquals(0, fileCount());
    }

    @Test void enforcesJwtOwnershipAdminSessionsAndActiveAccount() throws Exception {
        String id = send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText();
        for (String suffix : List.of("", "/image")) {
            mvc.perform(get("/api/me/submissions/"+id+suffix).header("Authorization", bearer(other))).andExpect(status().isNotFound());
            mvc.perform(get("/api/me/submissions/"+id+suffix)).andExpect(status().isUnauthorized());
            mvc.perform(get("/api/admin/submissions/"+id+suffix).session(ownerSession)).andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/submissions/"+id+suffix).session(adminSession)).andExpect(status().isOk());
        }
        mvc.perform(get("/api/admin/submissions/pending").session(ownerSession)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/submissions").session(ownerSession)).andExpect(status().isForbidden());
        mvc.perform(get("/admin/submissions/"+id).session(ownerSession)).andExpect(status().isForbidden());
        mvc.perform(post("/api/submissions")).andExpect(status().isUnauthorized());
        // Cookie session không thay thế được JWT khi gọi API mobile.
        mvc.perform(upload(metadata(UUID.randomUUID()), imageBytes).session(ownerSession)).andExpect(status().isUnauthorized());
        String previousToken = bearer(owner);
        owner.changeStatus(UserStatus.BLOCKED); users.saveAndFlush(owner);
        mvc.perform(get("/api/me/submissions").header("Authorization", previousToken)).andExpect(status().isUnauthorized());
    }

    @Test void rendersPendingAndDetailWithPrivateLocationOnlyForAdminAndPaginates() throws Exception {
        mvc.perform(get("/admin/submissions").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Chưa có đóng góp")));
        Map<String,Object> body = metadata(UUID.randomUUID());
        body.put("location", Map.of("latitude", new BigDecimal("10.75"), "longitude", new BigDecimal("106.67"), "recordedAt", "2025-01-01T00:00:00Z"));
        String id = send(body, imageBytes, ownerSession, 201).get("id").asText();
        send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201);
        mvc.perform(get("/api/me/submissions").header("Authorization", bearer(owner)).param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(content().string(not(containsString("latitude"))));
        mvc.perform(get("/api/admin/submissions/"+id).session(adminSession)).andExpect(status().isOk())
                .andExpect(jsonPath("$.location.latitude").value(10.75)).andExpect(jsonPath("$.userEmail").value(owner.getEmail()));
        mvc.perform(get("/admin/submissions").session(adminSession).param("size", "1"))
                .andExpect(status().isOk()).andExpect(content().string(containsString("87.0%")))
                .andExpect(content().string(containsString("Dự đoán AI — chưa xác nhận")))
                .andExpect(content().string(not(containsString("Duyệt đóng góp"))));
        mvc.perform(get("/admin/submissions/"+id).session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("10.75"))).andExpect(content().string(containsString("owner@example.test")));
        mvc.perform(get("/api/me/submissions").header("Authorization", bearer(owner)).param("size", "101")).andExpect(status().isBadRequest());
    }

    @Test void batchesLocationsAndKeepsMissingLocationsOnTheAdminPage() throws Exception {
        var withLocation = metadata(UUID.randomUUID());
        withLocation.put("location", Map.of("latitude", 10.75, "longitude", 106.67,
                "recordedAt", "2025-01-01T00:00:00Z"));
        String located = send(withLocation, imageBytes, ownerSession, 201).get("id").asText();
        String unlocated = send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText();
        clearInvocations(locations);

        mvc.perform(get("/api/admin/submissions/pending").param("size", "2").session(adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[?(@.submission.id == '" + located + "')].location.latitude", contains(10.75)))
                .andExpect(jsonPath("$.content[?(@.submission.id == '" + unlocated + "')].location.latitude").doesNotExist());
        verify(locations).findAllById(argThat(ids ->
                ids instanceof List<?> list && Set.copyOf(list).equals(Set.of(UUID.fromString(located), UUID.fromString(unlocated)))));
        verify(locations, never()).findById(any());
    }

    @Test void finishesDatabaseReadBeforeLoadingImagesAndPreservesStorageErrors() throws Exception {
        UUID id = pendingId(imageBytes, ownerSession);
        doAnswer(call -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
            return call.callRealMethod();
        }).when(images).load(anyString());
        mvc.perform(get("/api/me/submissions/{id}/image", id).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));
        mvc.perform(get("/api/admin/submissions/{id}/image", id).session(adminSession))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG));

        for (var outcome : List.of(HttpStatus.NOT_FOUND, HttpStatus.BAD_GATEWAY)) {
            doAnswer(call -> {
                assertFalse(TransactionSynchronizationManager.isActualTransactionActive());
                throw new ResponseStatusException(outcome);
            }).when(images).load(anyString());
            mvc.perform(get("/api/admin/submissions/{id}/image", id).session(adminSession))
                    .andExpect(status().is(outcome.value()));
        }
    }

    // REQ-18/19/20: duyệt và từ chối từ trang admin (form POST + CSRF), mỗi quyết định tạo đúng 1 thông báo.
    @Test void approvesAndRejectsFromAdminPageAndCreatesOneNotificationPerDecision() throws Exception {
        UUID first = UUID.fromString(send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText());
        UUID second = UUID.fromString(send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText());

        // Trang chi tiết có khu vực quyết định; loài AI dự đoán được chọn sẵn.
        var page = mvc.perform(get("/admin/submissions/" + first).session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Quyết định kiểm duyệt")))
                .andExpect(content().string(containsString("selected=\"selected\">Loài AI dự đoán"))).andReturn();
        CsrfToken csrf = (CsrfToken) page.getRequest().getAttribute(CsrfToken.class.getName());

        // Thiếu CSRF hoặc không phải admin thì bị chặn, không ghi gì.
        mvc.perform(post("/admin/submissions/" + first + "/approve").session(adminSession)
                .param("speciesId", predicted.getId().toString())).andExpect(status().isForbidden());
        mvc.perform(post("/admin/submissions/" + first + "/approve").session(ownerSession)
                .header(csrf.getHeaderName(), csrf.getToken())
                .param("speciesId", predicted.getId().toString())).andExpect(status().isForbidden());
        assertEquals(0, notifications.count());

        // Duyệt -> về hàng chờ kèm thông báo xanh; tạo 1 thông báo APPROVED cho người gửi.
        mvc.perform(post("/admin/submissions/" + first + "/approve").session(adminSession)
                        .header(csrf.getHeaderName(), csrf.getToken()).param("speciesId", predicted.getId().toString()))
                .andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/admin/submissions"))
                .andExpect(flash().attribute("successMessage", containsString("Đã duyệt")));
        assertEquals(SubmissionStatus.APPROVED, submissions.findById(first).orElseThrow().getStatus());
        assertEquals(1, notifications.count());

        // REQ-19: bấm Duyệt lần nữa với cùng loài -> thành công, KHÔNG tạo thêm thông báo.
        mvc.perform(post("/admin/submissions/" + first + "/approve").session(adminSession)
                        .header(csrf.getHeaderName(), csrf.getToken()).param("speciesId", predicted.getId().toString()))
                .andExpect(redirectedUrl("/admin/submissions"));
        assertEquals(1, notifications.count());

        // REQ-19: đã duyệt rồi lại Từ chối -> 409 (E403) hiện trên trang chi tiết, trạng thái giữ nguyên.
        mvc.perform(post("/admin/submissions/" + first + "/reject").session(adminSession)
                        .header(csrf.getHeaderName(), csrf.getToken()).param("reason", "Ảnh quá mờ để xác nhận"))
                .andExpect(redirectedUrl("/admin/submissions/" + first))
                .andExpect(flash().attribute("errorMessage", containsString("đã được xử lý; vui lòng tải lại")));
        assertEquals(SubmissionStatus.APPROVED, submissions.findById(first).orElseThrow().getStatus());

        // E402: loài không tồn tại; E401: lý do quá ngắn (sau khi bỏ khoảng trắng). Chữ đã gõ được giữ lại.
        mvc.perform(post("/admin/submissions/" + second + "/approve").session(adminSession)
                        .header(csrf.getHeaderName(), csrf.getToken()).param("speciesId", UUID.randomUUID().toString()))
                .andExpect(flash().attribute("errorMessage", containsString("Loài xác nhận không hợp lệ")));
        mvc.perform(post("/admin/submissions/" + second + "/reject").session(adminSession)
                        .header(csrf.getHeaderName(), csrf.getToken()).param("reason", "   ab   "))
                .andExpect(redirectedUrl("/admin/submissions/" + second))
                .andExpect(flash().attribute("errorMessage", containsString("5 đến 500")))
                .andExpect(flash().attribute("reasonDraft", "   ab   "));
        assertEquals(1, notifications.count());

        // Từ chối hợp lệ -> lý do được lưu đã bỏ khoảng trắng, tạo thông báo REJECTED.
        mvc.perform(post("/admin/submissions/" + second + "/reject").session(adminSession)
                        .header(csrf.getHeaderName(), csrf.getToken()).param("reason", "  Ảnh quá mờ để xác nhận  "))
                .andExpect(redirectedUrl("/admin/submissions"))
                .andExpect(flash().attribute("successMessage", containsString("Đã từ chối")));
        assertEquals("Ảnh quá mờ để xác nhận", submissions.findById(second).orElseThrow().getRejectionReason());
        mvc.perform(get("/api/me/submissions/{id}", second).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejectionReason").value("Ảnh quá mờ để xác nhận"));
        mvc.perform(get("/api/me/submissions/{id}", second).header("Authorization", bearer(other)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/me/submissions/{id}", first).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejectionReason").doesNotExist());
        assertEquals(NotificationType.REJECTED, notifications.findAll().stream()
                .filter(n -> n.getSubmission().getId().equals(second)).findFirst().orElseThrow().getType());

        // Người gửi thấy đủ 2 thông báo chưa đọc qua API của app (REQ-20); trang chi tiết không còn form.
        mvc.perform(get("/api/me/notifications").header("Authorization", bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2)).andExpect(jsonPath("$.unreadCount").value(2))
                .andExpect(content().string(containsString("Lý do: Ảnh quá mờ để xác nhận")))
                .andExpect(content().string(containsString("Quản trị viên xác nhận loài: Loài AI dự đoán.")));
        mvc.perform(get("/admin/submissions/" + first).session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Loài được xác nhận: Loài AI dự đoán")))
                .andExpect(content().string(not(containsString("Quyết định kiểm duyệt"))));
    }

    // Trang admin lọc theo trạng thái: mỗi tab chỉ hiện đúng trạng thái đó, có thông tin quyết định,
    // hàng chờ xếp mới gửi lên đầu (REQ-17), status sai -> 400.
    @Test void filtersAdminListByStatusAndOrdersPendingNewestFirst() throws Exception {
        UUID approved = UUID.fromString(send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText());
        UUID rejected = UUID.fromString(send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText());
        UUID older = UUID.fromString(send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText());
        UUID newer = UUID.fromString(send(metadata(UUID.randomUUID()), imageBytes, ownerSession, 201).get("id").asText());
        service.approve(admin.getId(), approved, predicted.getId());
        service.reject(admin.getId(), rejected, "Ảnh không rõ đặc điểm");

        // Hàng chờ (mặc định, không truyền status): còn 2, đóng góp mới gửi đứng trước.
        var pending = service.getAdminSubmissions(admin.getId(), SubmissionStatus.PENDING_REVIEW,
                org.springframework.data.domain.PageRequest.of(0, 10));
        assertEquals(List.of(newer, older), pending.getContent().stream().map(item -> item.submission().id()).toList());
        mvc.perform(get("/admin/submissions").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("2 đóng góp")))
                .andExpect(content().string(containsString("aria-current=\"page\" class=\"active\">Chờ xem xét")));

        // Tab Đã duyệt: có loài xác nhận và người duyệt; không lẫn đóng góp bị từ chối.
        mvc.perform(get("/admin/submissions").param("status", "APPROVED").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("1 đóng góp")))
                .andExpect(content().string(containsString("Loài xác nhận: Loài AI dự đoán")))
                .andExpect(content().string(containsString("Bởi Người kiểm thử")))
                .andExpect(content().string(not(containsString("Lý do:"))));

        // Tab Đã từ chối: có lý do; trang chi tiết hiện người quyết định và lý do, nút quay về đúng tab.
        mvc.perform(get("/admin/submissions").param("status", "REJECTED").session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Lý do: Ảnh không rõ đặc điểm")));
        mvc.perform(get("/admin/submissions/" + rejected).session(adminSession)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Lý do từ chối")))
                .andExpect(content().string(containsString("/admin/submissions?status=REJECTED")));

        // Trạng thái không có trong enum -> 400; người dùng thường không xem được tab nào.
        mvc.perform(get("/admin/submissions").param("status", "abc").session(adminSession)).andExpect(status().isBadRequest());
        mvc.perform(get("/admin/submissions").param("status", "APPROVED").session(ownerSession)).andExpect(status().isForbidden());
    }

    // REQ-18/E406: chỉ chặn khi trùng ĐỦ ba thứ: người gửi, ảnh, loài xác nhận.
    @Test void blocksDuplicateApprovalAndSuggestsRejectReason() throws Exception {
        Species another = species.saveAndFlush(new Species("Loài khác"));
        byte[] otherImage = pngBytes(9, 5);
        UUID first = pendingId(imageBytes, ownerSession), duplicate = pendingId(imageBytes, ownerSession);
        UUID sameImageOtherSpecies = pendingId(imageBytes, ownerSession);
        UUID sameSpeciesOtherImage = pendingId(otherImage, ownerSession);
        UUID otherSender = pendingId(imageBytes, otherSession);
        service.approve(admin.getId(), first, predicted.getId());

        var page = mvc.perform(get("/admin/submissions/" + duplicate).session(adminSession)).andReturn();
        CsrfToken csrf = (CsrfToken) page.getRequest().getAttribute(CsrfToken.class.getName());
        var blocked = mvc.perform(post("/admin/submissions/" + duplicate + "/approve").session(adminSession)
                        .header(csrf.getHeaderName(), csrf.getToken()).param("speciesId", predicted.getId().toString()))
                .andExpect(redirectedUrl("/admin/submissions/" + duplicate))
                .andExpect(flash().attribute("errorMessage", "Ảnh này đã có ghi nhận được duyệt cho loài đã chọn"))
                .andReturn();
        // Lý do gợi ý được điền sẵn vào ô Từ chối; đóng góp vẫn chờ duyệt, không có gì được tạo thêm.
        mvc.perform(get("/admin/submissions/" + duplicate).session(adminSession).flashAttrs(new HashMap<>(blocked.getFlashMap())))
                .andExpect(content().string(containsString(">Trùng ghi nhận cùng ảnh và loài</textarea>")));
        assertEquals(SubmissionStatus.PENDING_REVIEW, submissions.findById(duplicate).orElseThrow().getStatus());
        assertEquals(1, notifications.count()); assertEquals(1, diaryEntries.count());

        // Gửi lại quyết định của chính bản đã duyệt không bị coi là trùng với bản thân (REQ-19).
        service.approve(admin.getId(), first, predicted.getId());
        assertEquals(1, diaryEntries.count());

        // Khác một trong ba thứ thì vẫn duyệt được; bản trùng thì từ chối được với lý do gợi ý.
        service.approve(admin.getId(), sameImageOtherSpecies, another.getId());
        service.approve(admin.getId(), sameSpeciesOtherImage, predicted.getId());
        service.approve(admin.getId(), otherSender, predicted.getId());
        assertEquals(4, diaryEntries.count());
        service.reject(admin.getId(), duplicate, DuplicateApprovalException.SUGGESTED_REASON);
        assertEquals(SubmissionStatus.REJECTED, submissions.findById(duplicate).orElseThrow().getStatus());
    }

    // REQ-18: ghi quyết định, thông báo và nhật ký nằm trong một transaction, lỗi một bước thì hủy tất cả.
    @Test void diaryFailureRollsBackWholeApproval() throws Exception {
        UUID id = pendingId(imageBytes, ownerSession);
        doThrow(new IllegalStateException("lỗi lưu nhật ký")).when(diaryEntries).save(any());
        assertThrows(IllegalStateException.class, () -> service.approve(admin.getId(), id, predicted.getId()));

        Submission submission = submissions.findById(id).orElseThrow();
        assertEquals(SubmissionStatus.PENDING_REVIEW, submission.getStatus());
        assertEquals(0, notifications.count()); assertEquals(0, diaryEntries.count());
    }

    // REQ-19: hai admin duyệt hai đóng góp trùng nhau CÙNG LÚC -> đúng một bản được duyệt.
    // Lặp nhiều vòng vì lỗi do chạy đồng thời không phải lần nào cũng lộ ra.
    @Test void concurrentDuplicateApprovalsKeepExactlyOne() throws Exception {
        for (int round = 1; round <= 10; round++) {
            byte[] image = pngBytes(10 + round, 6);
            UUID left = pendingId(image, ownerSession), right = pendingId(image, ownerSession);
            CyclicBarrier start = new CyclicBarrier(2);
            int blocked = 0;
            try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
                List<Future<?>> results = new ArrayList<>();
                for (UUID id : List.of(left, right)) results.add(executor.submit(() -> {
                    start.await(15, TimeUnit.SECONDS);
                    return service.approve(admin.getId(), id, predicted.getId());
                }));
                for (Future<?> result : results) {
                    try { result.get(25, TimeUnit.SECONDS); }
                    catch (ExecutionException exception) {
                        assertInstanceOf(DuplicateApprovalException.class, exception.getCause()); blocked++;
                    }
                }
            }
            assertEquals(1, blocked); assertEquals(round, diaryEntries.count());
        }
    }

    // REQ-20: xem danh sách/chi tiết không đổi số chưa đọc; chỉ PATCH .../read mới đổi, gọi lại không giảm thêm.
    @Test void marksNotificationReadOnlyOnExplicitRequestAndLinksDiary() throws Exception {
        UUID approved = pendingId(imageBytes, ownerSession), rejected = pendingId(imageBytes, ownerSession);
        service.approve(admin.getId(), approved, predicted.getId());
        service.reject(admin.getId(), rejected, "Ảnh quá mờ để xác nhận");
        String diaryId = diaryEntries.findAll().getFirst().getId().toString();
        String approvedUrl = notificationUrl(approved), rejectedUrl = notificationUrl(rejected);

        // Danh sách: thông báo duyệt có mã nhật ký, thông báo từ chối thì không.
        var list = json.readTree(mvc.perform(get("/api/me/notifications").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.unreadCount").value(2)).andReturn().getResponse().getContentAsString());
        for (JsonNode item : list.get("content")) {
            if (item.get("type").asText().equals("APPROVED")) assertEquals(diaryId, item.get("diaryEntryId").asText());
            else assertTrue(item.get("diaryEntryId").isNull());
        }
        // Mở chi tiết hai lần: vẫn chưa đọc, số chưa đọc vẫn là 2. Mã nhật ký mở được mục nhật ký thật.
        for (int i = 0; i < 2; i++) mvc.perform(get(approvedUrl).header("Authorization", bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(false)).andExpect(jsonPath("$.diaryEntryId").value(diaryId));
        mvc.perform(get(rejectedUrl).header("Authorization", bearer(owner))).andExpect(jsonPath("$.diaryEntryId").value(nullValue()));
        mvc.perform(get("/api/me/diary/" + diaryId).header("Authorization", bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.submissionId").value(approved.toString()));
        expectUnread(2);

        // Của người khác, không tồn tại -> 404; không có JWT -> 401; id sai định dạng -> 400. Không có gì thay đổi.
        mvc.perform(patch(approvedUrl + "/read").header("Authorization", bearer(other))).andExpect(status().isNotFound());
        mvc.perform(patch("/api/me/notifications/" + UUID.randomUUID() + "/read").header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
        mvc.perform(patch(approvedUrl + "/read")).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/me/notifications/abc/read").header("Authorization", bearer(owner))).andExpect(status().isBadRequest());
        expectUnread(2);

        // Đánh dấu đọc: còn 1; gọi lại vẫn là 1 và thời điểm đọc giữ nguyên.
        mvc.perform(patch(approvedUrl + "/read").header("Authorization", bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true)).andExpect(jsonPath("$.unreadCount").value(1));
        Instant readAt = notificationOf(approved).getReadAt();
        mvc.perform(patch(approvedUrl + "/read").header("Authorization", bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(1));
        assertNotNull(readAt); assertEquals(readAt, notificationOf(approved).getReadAt());
        mvc.perform(get(approvedUrl).header("Authorization", bearer(owner))).andExpect(jsonPath("$.read").value(true));
        expectUnread(1);
    }

    @Test
    void exploresWholeRegionsWithCombinedFiltersAndKeepsExactGpsPrivate() throws Exception {
        Species common = mapSpecies("Loài công khai", "PUBLIC", "LC", true);
        Species second = mapSpecies("Loài công khai khác", "PUBLIC", "LC", true);
        Species restricted = mapSpecies("Chỉ quản trị", "ADMIN_ONLY", "LC", true);
        Species threatened = mapSpecies("Loài nguy cấp", "PUBLIC", "EN", true);
        Species inactive = mapSpecies("Loài ẩn", "PUBLIC", "LC", false);

        approveMapObservation(common, ownerSession, "2024-12-31T17:00:00Z", 106.67, 11);
        approveMapObservation(common, otherSession, "2025-01-01T10:00:00Z", 106.68, 12);
        approveMapObservation(common, ownerSession, "2025-01-01T17:00:00Z", 106.68, 13);
        approveMapObservation(common, ownerSession, "2025-01-01T10:00:00Z", 106.70, 14);
        approveMapObservation(second, ownerSession, "2025-01-01T10:00:00Z", 106.68, 15);
        approveMapObservation(restricted, ownerSession, "2025-01-01T10:00:00Z", 106.68, 16);
        approveMapObservation(threatened, ownerSession, "2025-01-01T10:00:00Z", 106.68, 17);
        approveMapObservation(inactive, ownerSession, "2025-01-01T10:00:00Z", 106.68, 18);

        mvc.perform(get("/api/map/species").header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].speciesId", containsInAnyOrder(common.getId().toString(), second.getId().toString())));
        mvc.perform(mapWindow("/api/map/regions").header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.count").value(4))
                .andExpect(jsonPath("$.summary.speciesCount").value(2));
        mvc.perform(mapWindow("/api/map/regions").header("Authorization", bearer(owner))
                        .param("speciesId", common.getId().toString()).param("mine", "true")
                        .param("fromDate", "2025-01-01").param("toDate", "2025-01-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.count").value(1))
                .andExpect(jsonPath("$.summary.species[0].speciesId").value(common.getId().toString()))
                .andExpect(jsonPath("$.regions[0].regionId").value("107:1066"))
                .andExpect(jsonPath("$.regions[0].longitude").value(106.65))
                .andExpect(jsonPath("$.regions[0].latitude").value(10.75))
                .andExpect(jsonPath("$.regions[0].submissionId").doesNotExist());
        mvc.perform(mapWindow("/api/map/regions/107:1066").header("Authorization", bearer(owner))
                        .param("speciesId", common.getId().toString()).param("mine", "true")
                        .param("fromDate", "2025-01-01").param("toDate", "2025-01-01"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.summary.count").value(1))
                .andExpect(jsonPath("$.summary.latestCapturedAt").value("2024-12-31T17:00:00Z"));
        mvc.perform(get("/api/map/regions/107:1066").header("Authorization", bearer(owner))
                        .param("speciesId", restricted.getId().toString()).param("mine", "true"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/map/regions/107:1066").header("Authorization", bearer(owner))
                        .param("speciesId", threatened.getId().toString()).param("mine", "true"))
                .andExpect(status().isNotFound());
        // Loài ẩn, loài chỉ quản trị viên xem và loài nguy cấp cùng ô 107:1066 không được đếm.
        long densityAll = densityAt(10.75, 106.65);
        inactive.changeActive(true);
        species.saveAndFlush(inactive);
        assertEquals(densityAll + 1, densityAt(10.75, 106.65)); // hiện lại loài thì ghi nhận được tính lại
    }

    @Test
    void rejectsMalformedMapFiltersAndRequiresJwt() throws Exception {
        mvc.perform(get("/api/map/regions")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/map/species")).andExpect(status().isUnauthorized());
        for (var invalid : Map.of("south", "NaN", "north", "10", "fromDate", "2025-02-30",
                "mine", "bad", "speciesId", "bad").entrySet()) {
            mvc.perform(get("/api/map/regions").header("Authorization", bearer(owner))
                            .param(invalid.getKey(), invalid.getValue()))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/map/regions").header("Authorization", bearer(owner))
                        .param("fromDate", "2025-02-01").param("toDate", "2025-01-01"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/map/regions/900:0").header("Authorization", bearer(owner)))
                .andExpect(status().isBadRequest());
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder mapWindow(String url) {
        return get(url).param("south", "10.74").param("north", "10.76")
                .param("west", "106.64").param("east", "106.69");
    }

    private long densityAt(double latitude, double longitude) throws Exception {
        var body = json.readTree(mvc.perform(get("/api/map/density").header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.cellSize").value(0.1))
                .andReturn().getResponse().getContentAsString());
        for (var cell : body.get("cells")) {
            if (cell.get("latitude").asDouble() == latitude && cell.get("longitude").asDouble() == longitude) {
                return cell.get("count").asLong();
            }
        }
        return 0;
    }

    private Species mapSpecies(String name, String visibility, String conservation, boolean active) {
        var item = new Species(name);
        ReflectionTestUtils.setField(item, "locationVisibility",
                org.vnwildlife.backend.species.enums.LocationVisibility.valueOf(visibility));
        ReflectionTestUtils.setField(item, "conservationStatus",
                org.vnwildlife.backend.species.enums.ConservationStatus.valueOf(conservation));
        ReflectionTestUtils.setField(item, "active", active);
        return species.saveAndFlush(item);
    }

    private void approveMapObservation(Species confirmed, MockHttpSession session, String capturedAt,
                                       double longitude, int imageWidth) throws Exception {
        var body = metadata(UUID.randomUUID());
        body.put("capturedAt", capturedAt);
        body.put("location", Map.of("latitude", 10.751, "longitude", longitude, "recordedAt", capturedAt));
        var id = UUID.fromString(send(body, pngBytes(imageWidth, 6), session, 201).get("id").asText());
        // Loài ẩn vẫn phải bị loại khi admin ẩn sau lần duyệt.
        boolean wasActive = confirmed.isActive();
        if (!wasActive) {
            ReflectionTestUtils.setField(confirmed, "active", true);
            species.saveAndFlush(confirmed);
        }
        service.approve(admin.getId(), id, confirmed.getId());
        if (!wasActive) {
            ReflectionTestUtils.setField(confirmed, "active", false);
            species.saveAndFlush(confirmed);
        }
    }

    private org.vnwildlife.backend.notification.entity.Notification notificationOf(UUID submissionId) {
        return notifications.findAll().stream().filter(n -> n.getSubmission().getId().equals(submissionId)).findFirst().orElseThrow();
    }
    private String notificationUrl(UUID submissionId) { return "/api/me/notifications/" + notificationOf(submissionId).getId(); }
    private void expectUnread(int count) throws Exception {
        mvc.perform(get("/api/me/notifications/unread-count").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.unreadCount").value(count));
    }

    private UUID pendingId(byte[] image, MockHttpSession session) throws Exception {
        return UUID.fromString(send(metadata(UUID.randomUUID()), image, session, 201).get("id").asText());
    }

    private byte[] pngBytes(int width, int height) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", output);
        return output.toByteArray();
    }

    private Map<String,Object> metadata(UUID clientId) {
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("clientSubmissionId", clientId); body.put("capturedAt", "2025-01-01T00:00:00Z");
        body.put("modelVersion", "wildlife-test-version"); body.put("modelClassCode", "Exact_Model_Code");
        body.put("confidence", new BigDecimal("0.87")); return body;
    }

    private MockMultipartHttpServletRequestBuilder upload(Map<String,Object> body, byte[] bytes) throws Exception {
        return multipart("/api/submissions").file(new MockMultipartFile("metadata", "", "application/json", json.writeValueAsBytes(body)))
                .file(new MockMultipartFile("image", "test.png", "image/png", bytes));
    }

    private JsonNode send(Map<String,Object> body, byte[] bytes, MockHttpSession session, int expectedStatus) throws Exception {
        // Các ca nghiệp vụ cũ giữ người gửi, nhưng request thật đi qua chữ ký JWT và bộ lọc API mới.
        var security = (org.springframework.security.core.context.SecurityContext)
                session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        var principal = (UserPrincipal) security.getAuthentication().getPrincipal();
        var result = mvc.perform(upload(body, bytes).header("Authorization", "Bearer " + tokens.issue(principal.getId(), principal.getTokenVersion()).value()))
                .andExpect(status().is(expectedStatus)).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private long fileCount() throws Exception { try (var files = Files.list(imageDirectory)) { return files.count(); } }
    private String bearer(User user) { return "Bearer " + tokens.issue(user.getId(), user.getTokenVersion()).value(); }
    private User account(String email, UserRole role) {
        User user = new User(email, "unused-test-hash", "Người kiểm thử");
        ReflectionTestUtils.setField(user, "role", role); return users.saveAndFlush(user);
    }
    private MockHttpSession session(User user) {
        UserPrincipal principal = new UserPrincipal(user); principal.eraseCredentials();
        var security = SecurityContextHolder.createEmptyContext();
        security.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        MockHttpSession session = new MockHttpSession(); session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, security); return session;
    }
}
