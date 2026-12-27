package org.vnwildlife.backend.whitebox.submission;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.media.LocalImageStorage.PreparedImage;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.submission.dto.CreateSubmissionRequest;
import org.vnwildlife.backend.submission.dto.SubmissionLocationRequest;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;
import org.vnwildlife.backend.submission.service.SubmissionService.CreationResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của SubmissionServiceImpl.createWithResult (WB-07).
class SubmissionCreateWhiteBoxTests extends SubmissionTestSupport {
    private static final UUID CLIENT_ID = UUID.fromString("dddddddd-1234-4234-8234-123456789012");
    private static final UUID WINNER_ID = UUID.fromString("cccccccc-1234-4234-8234-123456789012");
    private static final Instant CAPTURED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final String IMAGE_HASH = "h_img1";
    private static final String IMAGE_KEY = "anh-moi.jpg";

    private final MultipartFile image = new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[]{1});
    private Species speciesA;

    @BeforeEach
    void acceptImageAndSpecies() {
        speciesA = species(SPECIES_A, "Rắn lục đuôi đỏ");
        // Việc đọc và làm sạch ảnh đã có SubmissionImageStorageTests; ở đây chỉ cần kết quả của bước đó.
        var prepared = new PreparedImage(new byte[]{1}, "jpg", IMAGE_HASH);
        when(images.prepare(image)).thenReturn(prepared);
        when(images.store(prepared)).thenReturn(IMAGE_KEY);
        when(species.findByModelClassCode("Ran_Luc")).thenReturn(Optional.of(speciesA));
        when(submissions.findByUser_IdAndClientSubmissionId(SENDER_ID, CLIENT_ID)).thenReturn(Optional.empty());
    }

    @Test
    void path1_newWithLocation_createsSubmission() {
        // WB-07-01: đi hết hàm, có vị trí và độ chính xác.
        CreationResult result = create(request("0.90", location(new BigDecimal("12.5"))));

        assertTrue(result.created());
        assertEquals(SubmissionStatus.PENDING_REVIEW, result.submission().status());
        Submission saved = savedSubmission();
        assertSame(sender, saved.getUser());
        assertSame(speciesA, saved.getPredictedSpecies());
        assertNull(saved.getConfirmedSpecies());
        assertEquals(IMAGE_KEY, saved.getImageKey());
        assertEquals(IMAGE_HASH, saved.getImageSha256());
        SubmissionLocation savedLocation = savedLocation();
        assertSame(saved, savedLocation.getSubmission());
        assertEquals(10.762, savedLocation.getLatitude());
        assertEquals(106.66, savedLocation.getLongitude());
        assertEquals(12.5, savedLocation.getAccuracyMeters());
        verify(images, never()).delete(any()); // giao dịch thành công thì giữ ảnh
    }

    @Test
    void path2_existing_replays() {
        // WB-07-02: mã đã gửi trước đó -> trả bản cũ, không lưu ảnh lần hai.
        when(submissions.findByUser_IdAndClientSubmissionId(SENDER_ID, CLIENT_ID)).thenReturn(Optional.of(saved()));

        assertReplayed(create(request("0.90", null)));
        assertNothingStored();
    }

    @Test
    void path3_lowConfidence_throws() {
        // WB-07-03: 0,69 ngay dưới ngưỡng -> E303.
        assertError(HttpStatus.BAD_REQUEST, "Điểm tin cậy phải đạt ngưỡng nhận đóng góp 0.70",
                () -> create(request("0.69", null)));
        assertNothingStored();
    }

    @Test
    void path4_inactiveSpecies_throws() {
        // WB-07-04: E304 cho cả hai cách vào nhánh: mã không có, và loài đang ẩn.
        String reason = "Mã lớp mô hình không tồn tại hoặc loài đã ngừng hiển thị";
        when(species.findByModelClassCode("Ran_Luc")).thenReturn(Optional.empty());
        assertError(HttpStatus.BAD_REQUEST, reason, () -> create(request("0.90", null)));

        speciesA.changeActive(false);
        when(species.findByModelClassCode("Ran_Luc")).thenReturn(Optional.of(speciesA));
        assertError(HttpStatus.BAD_REQUEST, reason, () -> create(request("0.90", null)));
        assertNothingStored();
    }

    @Test
    void path5_noLocation_savesOnlySubmission() {
        // WB-07-05: người gửi không cho vị trí -> chỉ lưu đóng góp.
        assertTrue(create(request("0.90", null)).created());
        verify(submissions).saveAndFlush(any());
        verify(locations, never()).saveAndFlush(any());
    }

    @Test
    void path6_noAccuracy_savesNull() {
        // WB-07-06: có tọa độ nhưng thiết bị không báo độ chính xác.
        assertTrue(create(request("0.90", location(null))).created());
        assertNull(savedLocation().getAccuracyMeters());
    }

    @Test
    void path7_concurrentWinner_replays() {
        // WB-07-07: hai request cùng mã chạy đồng thời. Lần tìm đầu chưa thấy, lúc lưu bị trùng khóa,
        // lần tìm sau thấy bản của request kia -> trả bản đó và xóa ảnh vừa lưu.
        when(submissions.findByUser_IdAndClientSubmissionId(SENDER_ID, CLIENT_ID))
                .thenReturn(Optional.empty(), Optional.of(saved()));
        when(submissions.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("trùng khóa"));

        assertReplayed(create(request("0.90", null)));
        verify(images).delete(IMAGE_KEY);
    }

    @Test
    void path8_otherConstraint_rethrows() {
        // WB-07-08: lỗi ràng buộc khác, không phải gửi trùng -> ném lại đúng lỗi gốc và xóa ảnh vừa lưu.
        var original = new DataIntegrityViolationException("ràng buộc khác");
        when(submissions.saveAndFlush(any())).thenThrow(original);

        assertSame(original, assertThrows(DataIntegrityViolationException.class,
                () -> create(request("0.90", null))));
        verify(images).delete(IMAGE_KEY);
    }

    private CreationResult create(CreateSubmissionRequest request) {
        return service.createWithResult(SENDER_ID, request, image);
    }

    private CreateSubmissionRequest request(String confidence, SubmissionLocationRequest location) {
        return new CreateSubmissionRequest(CLIENT_ID, CAPTURED_AT, "V3", "Ran_Luc",
                new BigDecimal(confidence), location);
    }

    private SubmissionLocationRequest location(BigDecimal accuracy) {
        return new SubmissionLocationRequest(new BigDecimal("10.762"), new BigDecimal("106.66"), accuracy, CAPTURED_AT);
    }

    // Bản đã lưu trước đó, cùng nội dung với request("0.90", null).
    private Submission saved() {
        Submission saved = new Submission();
        ReflectionTestUtils.setField(saved, "id", WINNER_ID);
        saved.setClientSubmissionId(CLIENT_ID);
        saved.setUser(sender);
        saved.setPredictedSpecies(speciesA);
        saved.setConfidence(0.90);
        saved.setModelVersion("V3");
        saved.setCapturedAt(CAPTURED_AT);
        saved.setImageSha256(IMAGE_HASH);
        saved.setMetadataSha256(ReflectionTestUtils.invokeMethod(service, "metadataHash", request("0.90", null)));
        return saved;
    }

    private void assertReplayed(CreationResult result) {
        assertFalse(result.created());
        assertEquals(WINNER_ID, result.submission().id());
    }

    private void assertNothingStored() {
        verify(images, never()).store(any());
        verify(submissions, never()).saveAndFlush(any());
        verifyNoInteractions(locations);
    }

    private Submission savedSubmission() {
        var captor = ArgumentCaptor.forClass(Submission.class);
        verify(submissions).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private SubmissionLocation savedLocation() {
        var captor = ArgumentCaptor.forClass(SubmissionLocation.class);
        verify(locations).saveAndFlush(captor.capture());
        return captor.getValue();
    }
}
