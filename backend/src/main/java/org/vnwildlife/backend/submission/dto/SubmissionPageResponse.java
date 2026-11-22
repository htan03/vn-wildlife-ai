package org.vnwildlife.backend.submission.dto;

import org.springframework.data.domain.Page;
import java.util.List;

// JSON phân trang ổn định, không trả trực tiếp cấu trúc nội bộ của Spring Data Page.
public record SubmissionPageResponse<T>(List<T> content, int number, int size, long totalElements,
                                         int totalPages, boolean first, boolean last) {
    public static <T> SubmissionPageResponse<T> from(Page<T> page) {
        return new SubmissionPageResponse<>(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isFirst(), page.isLast());
    }
}
