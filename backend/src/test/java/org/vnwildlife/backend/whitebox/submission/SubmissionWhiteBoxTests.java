package org.vnwildlife.backend.whitebox.submission;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.diary.service.DiaryService;
import org.vnwildlife.backend.notification.service.NotificationService;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.submission.dto.CreateSubmissionRequest;
import org.vnwildlife.backend.submission.dto.SubmissionLocationRequest;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.submission.repository.SubmissionLocationRepository;
import org.vnwildlife.backend.submission.repository.SubmissionRepository;
import org.vnwildlife.backend.submission.service.SubmissionImageStorage;
import org.vnwildlife.backend.submission.service.SubmissionService.CreationResult;
import org.vnwildlife.backend.submission.service.imp.SubmissionServiceImpl;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// Kiểm thử riêng hai hàm private theo CFG, không khởi động Spring hoặc kết nối database.
class SubmissionWhiteBoxTests {
    private static final UUID SUBMISSION_ID = UUID.fromString("cccccccc-1234-4234-8234-123456789012");
    private static final UUID CLIENT_ID = UUID.fromString("dddddddd-1234-4234-8234-123456789012");
    private static final Instant CAPTURED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final String IMAGE_HASH = "h_img1";
    private static final String METADATA_HASH = "h_meta1";
    private static final String CONFLICT_REASON = "clientSubmissionId đã được dùng với ảnh hoặc metadata khác";
    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    private SubmissionRepository submissions;
    private SubmissionLocationRepository locations;
    private UserRepository users;
    private SpeciesRepository species;
    private SubmissionImageStorage images;
    private PlatformTransactionManager transactions;
    private SubmissionServiceImpl service;

    @BeforeAll
    static void openValidator() {
        // Dùng Bean Validation thật để chạy đúng các ràng buộc trên DTO và location lồng nhau.
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @BeforeEach
    void setUp() {
        // Các phụ thuộc hạ tầng được tách riêng; hai hàm đang xét không được ghi DB hoặc ảnh.
        submissions = mock(SubmissionRepository.class);
        locations = mock(SubmissionLocationRepository.class);
        users = mock(UserRepository.class);
        species = mock(SpeciesRepository.class);
        images = mock(SubmissionImageStorage.class);
        transactions = mock(PlatformTransactionManager.class);
        service = new SubmissionServiceImpl(submissions, locations, users, species, images,
                mock(NotificationService.class), mock(DiaryService.class),validator, transactions, new BigDecimal("0.70"));
    }

    @AfterEach
    void keepsWritesAndExternalServicesUnused() {
        // replay chỉ được đọc location ở nhánh dữ liệu cũ; không lưu lại đóng góp/ảnh.
        verifyNoInteractions(submissions, users, species, images, transactions);
    }

    @Test
    void replayPath1_matchingFingerprints_returnsExistingResult() {
        // WB-C-01: 1T → 2 → 4F → 5F → 7 → 8.
        CreationResult result = replay(existing(METADATA_HASH), request(null), IMAGE_HASH, METADATA_HASH);
        assertExistingResponse(result);
        verifyNoInteractions(locations);
    }

    @Test
    void replayPath2_matchingLegacyMetadata_returnsExistingResult() {
        // WB-C-02: 1F → 3 → 4F → 5F → 7 → 8; thực sự đối chiếu dữ liệu cũ.
        when(locations.findById(SUBMISSION_ID)).thenReturn(Optional.empty());
        CreationResult result = replay(existing(null), request(null), IMAGE_HASH, METADATA_HASH);
        assertExistingResponse(result);
        verify(locations).findById(SUBMISSION_ID);
        verifyNoMoreInteractions(locations);
    }

    @Test
    void replayPath3_changedImage_throwsConflict() {
        // WB-C-03: 1T → 2 → 4T → 6 → 8; vế metadata phía sau || bị bỏ qua.
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> replay(existing(METADATA_HASH), request(null), "h_img2", METADATA_HASH));
        assertConflict(error);
        verifyNoInteractions(locations);
    }

    @Test
    void replayPath4_changedMetadata_throwsConflict() {
        // WB-C-04: 1T → 2 → 4F → 5T → 6 → 8.
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> replay(existing(METADATA_HASH), request(null), IMAGE_HASH, "h_meta2"));
        assertConflict(error);
        verifyNoInteractions(locations);
    }

    @Test
    void validatePath1_completeLocation_acceptsRequest() {
        // WB-C-05: pilot có location và accuracyMeters; tất cả điều kiện dữ liệu hợp lệ.
        assertDoesNotThrow(() -> validate(request(location(new BigDecimal("12.5")))));
        verifyNoInteractions(locations);
    }

    @Test
    void validatePath2_nullRequest_throwsMissingMetadata() {
        // WB-C-06: request null đi thẳng tới throw, chưa gọi validator.
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> validate(null));
        assertBadRequest(error, "Thiếu metadata");
    }

    @Test
    void validatePath3_missingClientId_throwsConstraintMessage() {
        // WB-C-07: chỉ vi phạm một ràng buộc để thông báo đầu tiên xác định được.
        CreateSubmissionRequest request = new CreateSubmissionRequest(null, CAPTURED_AT,
                "yolov8n-1.0", "Ran_Luc", new BigDecimal("0.85"), null);
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> validate(request));
        assertBadRequest(error, "Thiếu mã đóng góp trên thiết bị.");
    }

    @Test
    void validatePath4_controlCharacter_throwsModelVersionError() {
        // WB-C-08: các ràng buộc DTO vẫn đạt; ký tự điều khiển bị chặn tại node 6.
        CreateSubmissionRequest request = new CreateSubmissionRequest(CLIENT_ID, CAPTURED_AT,
                "v1.0\u0007", "Ran_Luc", new BigDecimal("0.85"), null);
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> validate(request));
        assertBadRequest(error, "Phiên bản mô hình không được chứa ký tự điều khiển");
    }

    @Test
    void validatePath5_noLocation_acceptsRequest() {
        // WB-C-09: node 9F; không kiểm tra tọa độ khi người gửi không cung cấp vị trí.
        assertDoesNotThrow(() -> validate(request(null)));
    }

    @Test
    void validatePath6_noAccuracy_acceptsRequest() {
        // WB-C-10: có tọa độ, node 11F vì accuracyMeters là trường tùy chọn.
        assertDoesNotThrow(() -> validate(request(location(null))));
    }

    @Test
    void additional_legacyMetadataMismatch_throwsConflict() {
        // WB-C-11: dữ liệu cũ không có fingerprint nhưng phiên bản mô hình khác request.
        Submission existing = existing(null);
        existing.setModelVersion("another-version");
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> replay(existing, request(null), IMAGE_HASH, METADATA_HASH));
        assertConflict(error);
        verifyNoInteractions(locations);
    }

    @Test
    void additional_accuracyDoubleOverflow_throwsNumericError() {
        // WB-C-12: Bean Validation cho số dương này qua, finite phát hiện double bị tràn.
        CreateSubmissionRequest request = request(location(new BigDecimal("1E10000")));
        assertTrue(validator.validate(request).isEmpty());
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> validate(request));
        assertBadRequest(error, "Giá trị số vượt phạm vi cho phép");
    }

    @Test
    void additional_invalidLatitude_throwsNestedConstraintMessage() {
        // WB-C-13: @Valid kiểm tra DTO location lồng nhau, không chỉ các trường bên ngoài.
        var location = new SubmissionLocationRequest(new BigDecimal("91"), new BigDecimal("106.77"),
                new BigDecimal("12.5"), CAPTURED_AT);
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> validate(request(location)));
        assertBadRequest(error, "Vĩ độ phải từ -90 đến 90.");
    }

    private CreationResult replay(Submission existing, CreateSubmissionRequest request,
                                  String imageHash, String metadataHash) {
        // Gọi đúng hàm private hiện có, không đổi visibility của code nghiệp vụ để phục vụ test.
        return ReflectionTestUtils.invokeMethod(service, "replay", existing, request, imageHash, metadataHash);
    }

    private void validate(CreateSubmissionRequest request) {
        ReflectionTestUtils.invokeMethod(service, "validate", (Object) request);
    }

    private Submission existing(String metadataHash) {
        Species predicted = new Species("Rắn lục đuôi đỏ");
        ReflectionTestUtils.setField(predicted, "id", UUID.fromString("eeeeeeee-1234-4234-8234-123456789012"));
        ReflectionTestUtils.setField(predicted, "modelClassCode", "Ran_Luc");
        Submission existing = new Submission();
        ReflectionTestUtils.setField(existing, "id", SUBMISSION_ID);
        existing.setClientSubmissionId(CLIENT_ID);
        existing.setImageSha256(IMAGE_HASH);
        existing.setMetadataSha256(metadataHash);
        existing.setModelVersion("yolov8n-1.0");
        existing.setPredictedSpecies(predicted);
        existing.setConfidence(0.85);
        existing.setCapturedAt(CAPTURED_AT);
        return existing;
    }

    private CreateSubmissionRequest request(SubmissionLocationRequest location) {
        return new CreateSubmissionRequest(CLIENT_ID, CAPTURED_AT, "yolov8n-1.0", "Ran_Luc",
                new BigDecimal("0.85"), location);
    }

    private SubmissionLocationRequest location(BigDecimal accuracy) {
        return new SubmissionLocationRequest(new BigDecimal("10.85"), new BigDecimal("106.77"),
                accuracy, CAPTURED_AT);
    }

    private void assertExistingResponse(CreationResult result) {
        assertNotNull(result);
        assertFalse(result.created());
        assertEquals(SUBMISSION_ID, result.submission().id());
        assertEquals(CLIENT_ID, result.submission().clientSubmissionId());
        assertEquals("yolov8n-1.0", result.submission().modelVersion());
        assertEquals("Rắn lục đuôi đỏ", result.submission().predictedSpeciesName());
        assertEquals(SubmissionStatus.PENDING_REVIEW, result.submission().status());
    }

    private void assertConflict(ResponseStatusException error) {
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals(CONFLICT_REASON, error.getReason());
    }

    private void assertBadRequest(ResponseStatusException error, String reason) {
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        assertEquals(reason, error.getReason());
    }
}
