package org.vnwildlife.backend.diary.service.imp;

import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.diary.dto.DiaryEntryResponse;
import org.vnwildlife.backend.diary.dto.DiaryPageResponse;
import org.vnwildlife.backend.diary.entity.DiaryEntry;
import org.vnwildlife.backend.diary.repository.DiaryEntryRepository;
import org.vnwildlife.backend.diary.service.DiaryService;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.UUID;

@Service
public class DiaryServiceImpl implements DiaryService {
    private final DiaryEntryRepository diaryEntryRepository;

    public DiaryServiceImpl(DiaryEntryRepository diaryEntryRepository) {
        this.diaryEntryRepository = diaryEntryRepository;
    }

    // (1) Hàm gọi: approve() trong SubmissionServiceImpl. Bắt buộc có transaction sẵn.
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void createForApproval(Submission submission) {
        // Việc 1: chỉ đóng góp đã duyệt mới có nhật ký
        if (submission.getStatus() != SubmissionStatus.APPROVED) {
            throw new IllegalStateException(
                    "Chỉ tạo nhật ký cho đóng góp đã duyệt, trạng thái hiện tại: " + submission.getStatus());
        }
        // Việc 2: đã có mục nhật ký thì dừng
        if (diaryEntryRepository.existsBySubmission_Id(submission.getId())) {
            return;
        }
        // Việc 3: tạo và lưu
        diaryEntryRepository.save(new DiaryEntry(submission));
    }

    // (2) Hàm gọi: controller, GET /api/me/diary
    @Override
    @Transactional(readOnly = true)
    public DiaryPageResponse listMine(UUID authenticatedUserId, Pageable pageable) {
        return DiaryPageResponse.from(
                diaryEntryRepository.findByUser_Id(authenticatedUserId, pageable)
                        .map(DiaryEntryResponse::from));
    }

    // (3) Hàm gọi: controller, GET /api/me/diary/{id}
    @Override
    @Transactional(readOnly = true)
    public DiaryEntryResponse getMine(UUID authenticatedUserId, UUID entryId) {
        return diaryEntryRepository.findByIdAndUser_Id(entryId, authenticatedUserId)
                .map(DiaryEntryResponse::from)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Không tìm thấy mục nhật ký"));
    }
}