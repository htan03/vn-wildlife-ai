package org.vnwildlife.backend.user.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.service.UserAvatarService;

import java.util.UUID;

@RestController
public class UserAvatarController {
    private final UserAvatarService avatars;

    public UserAvatarController(UserAvatarService avatars) {
        this.avatars = avatars;
    }

    @PutMapping(value = "/api/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public UserResponse replace(@AuthenticationPrincipal UserPrincipal principal,
                                @RequestPart("image") MultipartFile image) {
        // ID luôn lấy từ JWT. Dữ liệu multipart không quyết định ảnh sẽ gắn vào tài khoản nào.
        return avatars.replace(principal.getId(), image);
    }

    // Gỡ ảnh: trả về hồ sơ mới với avatarUrl = null, app hiện biểu tượng mặc định.
    @DeleteMapping("/api/me/avatar")
    public UserResponse remove(@AuthenticationPrincipal UserPrincipal principal) {
        return avatars.remove(principal.getId());
    }

    @GetMapping("/api/me/avatar")
    public ResponseEntity<Resource> ownAvatar(@AuthenticationPrincipal UserPrincipal principal) {
        return imageResponse(avatars.getOwnAvatar(principal.getId()));
    }

    @GetMapping("/api/admin/users/{id}/avatar")
    public ResponseEntity<Resource> adminAvatar(@PathVariable UUID id) {
        // Đường dẫn admin đi qua cơ chế session và phân quyền quản trị hiện có.
        return imageResponse(avatars.getAvatarForAdmin(id));
    }

    private ResponseEntity<Resource> imageResponse(Resource image) {
        MediaType mediaType = image.getFilename().endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        // URL giữ nguyên sau khi thay ảnh. Không cache để giao diện luôn lấy ảnh mới nhất.
        return ResponseEntity.ok().contentType(mediaType).cacheControl(CacheControl.noStore())
                .header("X-Content-Type-Options", "nosniff").body(image);
    }
}
