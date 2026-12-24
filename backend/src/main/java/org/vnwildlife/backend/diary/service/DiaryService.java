package org.vnwildlife.backend.diary.service;

import org.springframework.data.domain.Pageable;
import org.vnwildlife.backend.diary.dto.DiaryEntryResponse;
import org.vnwildlife.backend.diary.dto.DiaryPageResponse;
import org.vnwildlife.backend.submission.entity.Submission;

import java.util.UUID;

public interface DiaryService {

    // Tạo mục nhật ký khi admin duyệt; đã có rồi thì bỏ qua. Phải gọi trong transaction duyệt.
    void createForApproval(Submission submission);

    // Danh sách nhật ký của tôi (có phân trang)
    DiaryPageResponse listMine(UUID authenticatedUserId, Pageable pageable);

    // Chi tiết một mục; không có hoặc của người khác -> 404
    DiaryEntryResponse getMine(UUID authenticatedUserId, UUID entryId);
}