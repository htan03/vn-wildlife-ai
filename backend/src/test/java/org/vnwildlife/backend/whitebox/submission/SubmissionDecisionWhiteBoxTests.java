package org.vnwildlife.backend.whitebox.submission;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.submission.dto.AdminSubmissionResponse;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.submission.service.DuplicateApprovalException;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của hai hàm duyệt (WB-08) và từ chối (WB-09) trong SubmissionServiceImpl.
class SubmissionDecisionWhiteBoxTests extends SubmissionTestSupport {
    private static final UUID SUBMISSION_ID = UUID.fromString("cccccccc-1234-4234-8234-123456789012");
    private static final String IMAGE_HASH = "h_img1";
    private static final String REASON = "Ảnh quá mờ, chụp lại";
    private static final String NOT_FOUND = "Không tìm thấy đóng góp";                               // E307
    private static final String INVALID_REASON = "Vui lòng nhập lý do từ chối (5 đến 500 ký tự)";    // E401
    private static final String INVALID_SPECIES = "Loài xác nhận không hợp lệ";                       // E402
    private static final String ALREADY_DECIDED = "Đóng góp đã được xử lý; vui lòng tải lại";        // E403

    private Species speciesA;
    private Species speciesB;
    private Submission submission; // mặc định ở trạng thái Chờ duyệt

    @BeforeEach
    void createSubmission() {
        speciesA = species(SPECIES_A, "Cheo cheo");
        speciesB = species(SPECIES_B, "Khỉ đuôi dài");
        submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", SUBMISSION_ID);
        submission.setUser(sender);
        submission.setPredictedSpecies(speciesA);
        submission.setConfidence(0.85);
        submission.setImageSha256(IMAGE_HASH);
        when(submissions.findForUpdate(SUBMISSION_ID)).thenReturn(Optional.of(submission));
        when(species.findByIdAndActiveTrue(SPECIES_A)).thenReturn(Optional.of(speciesA));
        when(species.findByIdAndActiveTrue(SPECIES_B)).thenReturn(Optional.of(speciesB));
    }

    // ---------- approve ----------

    @Test
    void approvePath1_pending_approves() {
        // WB-08-01: đi hết hàm, admin đổi sang loài B.
        AdminSubmissionResponse response = service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_B);

        assertEquals(SubmissionStatus.APPROVED, response.submission().status());
        assertSame(speciesB, submission.getConfirmedSpecies());
        assertSame(admin, submission.getReviewedBy());
        assertNotNull(submission.getReviewedAt());
        verify(notifications).createForDecision(submission);
        verify(diary).createForApproval(submission);
    }

    @Test
    void approvePath2_missing_throwsNotFound() {
        // WB-08-02: không có đóng góp -> E307.
        when(submissions.findForUpdate(SUBMISSION_ID)).thenReturn(Optional.empty());

        assertError(HttpStatus.NOT_FOUND, NOT_FOUND, () -> service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_A));
        assertNothingCreated();
    }

    @Test
    void approvePath3_sameDecision_returnsSaved() {
        // WB-08-03: bấm Duyệt lần hai với cùng loài -> trả kết quả cũ, không tạo thêm gì (REQ-19).
        submission.approve(speciesA, admin);
        var firstReviewedAt = submission.getReviewedAt();

        AdminSubmissionResponse response = service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_A);

        assertEquals(SubmissionStatus.APPROVED, response.submission().status());
        assertEquals(firstReviewedAt, submission.getReviewedAt());
        assertNothingCreated();
    }

    @Test
    void approvePath4_approvedWithoutSpecies_throwsConflict() {
        // WB-08-04: dữ liệu bất thường, APPROVED nhưng thiếu loài xác nhận -> E403, không lỗi null.
        submission.setStatus(SubmissionStatus.APPROVED);

        assertError(HttpStatus.CONFLICT, ALREADY_DECIDED, () -> service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_A));
        assertNothingCreated();
    }

    @Test
    void approvePath5_otherSpecies_throwsConflict() {
        // WB-08-05: đã duyệt loài A, nay gửi loài B -> E403, vẫn giữ loài A.
        submission.approve(speciesA, admin);

        assertError(HttpStatus.CONFLICT, ALREADY_DECIDED, () -> service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_B));
        assertSame(speciesA, submission.getConfirmedSpecies());
        assertNothingCreated();
    }

    @Test
    void approvePath6_rejected_throwsConflict() {
        // WB-08-06: đã từ chối rồi thì không duyệt lại được -> E403.
        submission.reject(REASON, admin);

        assertError(HttpStatus.CONFLICT, ALREADY_DECIDED, () -> service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_A));
        assertEquals(SubmissionStatus.REJECTED, submission.getStatus());
        assertNothingCreated();
    }

    @Test
    void approvePath7_nullSpecies_throwsInvalid() {
        // WB-08-07: chưa chọn loài -> E402, không cần tìm trong bảng loài.
        assertError(HttpStatus.BAD_REQUEST, INVALID_SPECIES, () -> service.approve(ADMIN_ID, SUBMISSION_ID, null));
        assertStillPending();
        verifyNoInteractions(species);
    }

    @Test
    void approvePath8_inactiveSpecies_throwsInvalid() {
        // WB-08-08: loài đã ẩn hoặc không tồn tại -> E402.
        when(species.findByIdAndActiveTrue(SPECIES_A)).thenReturn(Optional.empty());

        assertError(HttpStatus.BAD_REQUEST, INVALID_SPECIES, () -> service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_A));
        assertStillPending();
    }

    @Test
    void approvePath9_duplicate_throwsDuplicate() {
        // WB-08-09: cùng người, cùng ảnh, cùng loài đã có bản được duyệt -> E406.
        when(submissions.existsByUser_IdAndImageSha256AndConfirmedSpecies_IdAndStatus(
                SENDER_ID, IMAGE_HASH, SPECIES_A, SubmissionStatus.APPROVED)).thenReturn(true);

        assertThrows(DuplicateApprovalException.class, () -> service.approve(ADMIN_ID, SUBMISSION_ID, SPECIES_A));
        assertStillPending();
        // Phải khóa dòng người gửi TRƯỚC khi kiểm tra trùng, để hai admin duyệt cùng lúc không lọt cả hai.
        var order = inOrder(users, submissions);
        order.verify(users).findByIdForApproval(SENDER_ID);
        order.verify(submissions).existsByUser_IdAndImageSha256AndConfirmedSpecies_IdAndStatus(any(), any(), any(), any());
    }

    // ---------- reject ----------

    @Test
    void rejectPath1_pending_rejects() {
        // WB-09-01: đi hết hàm; khoảng trắng hai đầu lý do bị bỏ.
        AdminSubmissionResponse response = service.reject(ADMIN_ID, SUBMISSION_ID, "  " + REASON + "  ");

        assertEquals(SubmissionStatus.REJECTED, response.submission().status());
        assertEquals(REASON, submission.getRejectionReason());
        assertSame(admin, submission.getReviewedBy());
        verify(notifications).createForDecision(submission);
        verifyNoInteractions(diary); // bị từ chối thì không có nhật ký
    }

    @Test
    void rejectPath2_nullReason_throws() {
        // WB-09-02: không có lý do -> E401.
        assertInvalidReason(null);
    }

    @Test
    void rejectPath3_shortReason_throws() {
        // WB-09-03: 4 ký tự, ngay dưới biên -> E401.
        assertInvalidReason("abcd");
    }

    @Test
    void rejectPath4_longReason_throws() {
        // WB-09-04: 501 ký tự, ngay trên biên -> E401.
        assertInvalidReason("a".repeat(501));
    }

    @Test
    void rejectPath5_missing_throwsNotFound() {
        // WB-09-05: không có đóng góp -> E307.
        when(submissions.findForUpdate(SUBMISSION_ID)).thenReturn(Optional.empty());

        assertError(HttpStatus.NOT_FOUND, NOT_FOUND, () -> service.reject(ADMIN_ID, SUBMISSION_ID, REASON));
        assertNothingCreated();
    }

    @Test
    void rejectPath6_sameReason_returnsSaved() {
        // WB-09-06: gửi lại đúng lý do cũ -> trả kết quả cũ, không tạo thêm thông báo.
        submission.reject(REASON, admin);

        AdminSubmissionResponse response = service.reject(ADMIN_ID, SUBMISSION_ID, REASON);

        assertEquals(SubmissionStatus.REJECTED, response.submission().status());
        assertNothingCreated();
    }

    @Test
    void rejectPath7_otherReason_throwsConflict() {
        // WB-09-07: đã từ chối, nay gửi lý do khác -> E403, giữ lý do cũ.
        submission.reject(REASON, admin);

        assertError(HttpStatus.CONFLICT, ALREADY_DECIDED,
                () -> service.reject(ADMIN_ID, SUBMISSION_ID, "Không thấy con vật"));
        assertEquals(REASON, submission.getRejectionReason());
        assertNothingCreated();
    }

    @Test
    void rejectPath8_approved_throwsConflict() {
        // WB-09-08: đã duyệt thì không từ chối được -> E403.
        submission.approve(speciesA, admin);

        assertError(HttpStatus.CONFLICT, ALREADY_DECIDED, () -> service.reject(ADMIN_ID, SUBMISSION_ID, REASON));
        assertEquals(SubmissionStatus.APPROVED, submission.getStatus());
        assertNothingCreated();
    }

    private void assertInvalidReason(String reason) {
        assertError(HttpStatus.BAD_REQUEST, INVALID_REASON, () -> service.reject(ADMIN_ID, SUBMISSION_ID, reason));
        assertStillPending();
    }

    private void assertStillPending() {
        assertEquals(SubmissionStatus.PENDING_REVIEW, submission.getStatus());
        assertNothingCreated();
    }

    private void assertNothingCreated() {
        verifyNoInteractions(notifications, diary);
    }
}
