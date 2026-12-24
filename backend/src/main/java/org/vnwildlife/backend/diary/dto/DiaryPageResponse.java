package org.vnwildlife.backend.diary.dto;

import org.springframework.data.domain.Page;

import java.util.List;

// Một trang nhật ký cho GET /api/me/diary
public record DiaryPageResponse(
        List<DiaryEntryResponse> content,
        int number,
        int size,
        long totalElements,
        int totalPages
) {
    public static DiaryPageResponse from(Page<DiaryEntryResponse> page) {
        return new DiaryPageResponse(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages());
    }
}