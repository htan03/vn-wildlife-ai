package org.vnwildlife.backend.diary.controller;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.diary.dto.DiaryEntryResponse;
import org.vnwildlife.backend.diary.dto.DiaryPageResponse;
import org.vnwildlife.backend.diary.service.DiaryService;

import java.util.UUID;

@RestController
@RequestMapping("/api/me/diary")
public class DiaryController {
    private final DiaryService diaryService;

    public DiaryController(DiaryService diaryService) {
        this.diaryService = diaryService;
    }

    // Hàm 1: danh sách, GET /api/me/diary. Trang chủ của app gọi với ?size=3
    @GetMapping
    public DiaryPageResponse list(@AuthenticationPrincipal UserPrincipal principal,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "20") int size) {
        return diaryService.listMine(principal.getId(), paging(page, size));
    }

    // Hàm 2: chi tiết, GET /api/me/diary/{id}
    @GetMapping("/{id}")
    public DiaryEntryResponse detail(@AuthenticationPrincipal UserPrincipal principal,
                                     @PathVariable UUID id) {
        return diaryService.getMine(principal.getId(), id);
    }

    // Hàm phụ: kiểm tra tham số, sắp theo ngày chụp mới nhất ở trên
    private static PageRequest paging(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page phải >= 0, size từ 1 đến 100");
        }
        return PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "submission.capturedAt", "id"));
    }
}