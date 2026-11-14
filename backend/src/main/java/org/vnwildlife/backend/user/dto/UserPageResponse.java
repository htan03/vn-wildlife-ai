package org.vnwildlife.backend.user.dto;

import org.springframework.data.domain.Page;

import java.util.List;

// Giữ cấu trúc JSON phân trang ổn định, chỉ chứa DTO người dùng và thông tin trang.
public record UserPageResponse(
        List<UserResponse> content,
        int number,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last
) {
    public static UserPageResponse from(Page<UserResponse> page) {
        return new UserPageResponse(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isFirst(), page.isLast());
    }
}
