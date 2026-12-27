package org.vnwildlife.backend.whitebox.notification;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.diary.repository.DiaryEntryRepository;
import org.vnwildlife.backend.notification.entity.Notification;
import org.vnwildlife.backend.notification.enums.NotificationType;
import org.vnwildlife.backend.notification.repository.NotificationRepository;
import org.vnwildlife.backend.notification.service.imp.NotificationServiceImpl;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.user.entity.User;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của NotificationServiceImpl.createForDecision (WB-10). Repository là mock.
class NotificationWhiteBoxTests {
    private static final UUID SUBMISSION_ID = UUID.fromString("cccccccc-1234-4234-8234-123456789012");
    private final User sender = new User("user01@vnwildlife.test", "$hash", "An");
    private NotificationRepository notifications;
    private NotificationServiceImpl service;

    @BeforeEach
    void setUp() {
        notifications = mock(NotificationRepository.class);
        service = new NotificationServiceImpl(notifications, mock(DiaryEntryRepository.class));
    }

    @Test
    void path1_existing_doesNothing() {
        // WB-10-01: đóng góp này đã có thông báo -> không tạo cái thứ hai.
        when(notifications.existsBySubmission_Id(SUBMISSION_ID)).thenReturn(true);

        service.createForDecision(submission(SubmissionStatus.APPROVED));

        verify(notifications, never()).save(any());
    }

    @Test
    void path2_approved_savesApproved() {
        // WB-10-02
        assertSaved(SubmissionStatus.APPROVED, NotificationType.APPROVED);
    }

    @Test
    void path3_rejected_savesRejected() {
        // WB-10-03
        assertSaved(SubmissionStatus.REJECTED, NotificationType.REJECTED);
    }

    @Test
    void path4_pending_throws() {
        // WB-10-04: chưa có quyết định thì không được tạo thông báo.
        assertThrows(IllegalStateException.class,
                () -> service.createForDecision(submission(SubmissionStatus.PENDING_REVIEW)));
        verify(notifications, never()).save(any());
    }

    private void assertSaved(SubmissionStatus status, NotificationType expectedType) {
        Submission submission = submission(status);

        service.createForDecision(submission);

        var captor = ArgumentCaptor.forClass(Notification.class);
        verify(notifications).save(captor.capture());
        assertEquals(expectedType, captor.getValue().getType());
        assertSame(submission, captor.getValue().getSubmission());
        assertSame(sender, captor.getValue().getUser()); // gửi cho đúng người đóng góp
        assertFalse(captor.getValue().isRead());
    }

    private Submission submission(SubmissionStatus status) {
        Submission submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", SUBMISSION_ID);
        submission.setUser(sender);
        submission.setStatus(status);
        return submission;
    }
}
