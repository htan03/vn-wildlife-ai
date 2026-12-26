package org.vnwildlife.backend.whitebox.diary;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.diary.entity.DiaryEntry;
import org.vnwildlife.backend.diary.repository.DiaryEntryRepository;
import org.vnwildlife.backend.diary.service.imp.DiaryServiceImpl;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.user.entity.User;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// Đường cơ sở của DiaryServiceImpl.createForApproval (WB-11). Repository là mock.
class DiaryWhiteBoxTests {
    private static final UUID SUBMISSION_ID = UUID.fromString("cccccccc-1234-4234-8234-123456789012");
    private final User sender = new User("user01@vnwildlife.test", "$hash", "An");
    private DiaryEntryRepository entries;
    private DiaryServiceImpl service;

    @BeforeEach
    void setUp() {
        entries = mock(DiaryEntryRepository.class);
        service = new DiaryServiceImpl(entries);
    }

    @Test
    void path1_approved_savesEntry() {
        // WB-11-01: vừa được duyệt, chưa có nhật ký -> lưu một mục cho người gửi.
        Submission submission = submission(SubmissionStatus.APPROVED);

        service.createForApproval(submission);

        var captor = ArgumentCaptor.forClass(DiaryEntry.class);
        verify(entries).save(captor.capture());
        assertSame(submission, captor.getValue().getSubmission());
        assertSame(sender, captor.getValue().getUser());
    }

    @Test
    void path2_notApproved_throws() {
        // WB-11-02: đóng góp bị từ chối không được vào nhật ký.
        assertThrows(IllegalStateException.class,
                () -> service.createForApproval(submission(SubmissionStatus.REJECTED)));
        verify(entries, never()).save(any());
    }

    @Test
    void path3_existing_doesNothing() {
        // WB-11-03: đã có mục nhật ký -> không tạo thêm.
        when(entries.existsBySubmission_Id(SUBMISSION_ID)).thenReturn(true);

        service.createForApproval(submission(SubmissionStatus.APPROVED));

        verify(entries, never()).save(any());
    }

    private Submission submission(SubmissionStatus status) {
        Submission submission = new Submission();
        ReflectionTestUtils.setField(submission, "id", SUBMISSION_ID);
        submission.setUser(sender);
        submission.setStatus(status);
        return submission;
    }
}
