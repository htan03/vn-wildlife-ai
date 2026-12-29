package org.vnwildlife.backend.user.service;

import org.vnwildlife.backend.media.ImageStore.StoredImage;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.user.dto.UserResponse;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserStatus;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class UserAvatarService {
    private final UserRepository users;
    private final AvatarImageStorage images;

    public UserAvatarService(UserRepository users, AvatarImageStorage images) {
        this.users = users;
        this.images = images;
    }

    @Transactional
    public UserResponse replace(UUID userId, MultipartFile image) {
        // Giải mã ảnh trước khi khóa dòng để các thao tác khác không phải chờ xử lý ảnh.
        var prepared = images.prepare(image);
        User user = requireActiveUser(users.findByIdForAvatarUpdate(userId).orElseThrow(this::userNotFound));
        String oldKey = user.getAvatarImageKey();
        String newKey = images.store(prepared);

        // Database không quản lý file: giữ ảnh cũ đến lúc lưu thành công và dọn ảnh mới nếu rollback.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED && oldKey != null) {
                    images.delete(oldKey);
                } else if (status == STATUS_ROLLED_BACK) {
                    images.delete(newKey);
                }
            }
        });

        user.changeAvatar(newKey);
        return UserResponse.from(users.saveAndFlush(user));
    }

    // Gỡ ảnh đại diện (REQ-04). Hàm gọi: UserAvatarController, DELETE /api/me/avatar
    @Transactional
    public UserResponse remove(UUID userId) {
        // Khóa dòng như lúc đổi ảnh: gỡ và đổi ảnh cùng lúc phải lần lượt, để xóa đúng file cũ.
        User user = requireActiveUser(users.findByIdForAvatarUpdate(userId).orElseThrow(this::userNotFound));
        String oldKey = user.getAvatarImageKey();
        // Chưa có ảnh: không báo lỗi, không thay đổi gì.
        if (oldKey == null) {
            return UserResponse.from(user);
        }

        // Chỉ xóa file SAU KHI database lưu xong. Xóa trước mà lưu lỗi thì tài khoản trỏ tới ảnh không còn.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                images.delete(oldKey);
            }
        });

        user.changeAvatar(null);
        return UserResponse.from(users.saveAndFlush(user));
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public StoredImage getOwnAvatar(UUID userId) {
        // findById đọc trạng thái và key; transaction của repository kết thúc trước lúc tải ảnh.
        return images.load(requireActiveUser(findUser(userId)).getAvatarImageKey());
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public StoredImage getAvatarForAdmin(UUID userId) {
        return images.load(findUser(userId).getAvatarImageKey());
    }

    private User findUser(UUID userId) {
        return users.findById(userId).orElseThrow(this::userNotFound);
    }

    private User requireActiveUser(User user) {
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tài khoản không còn hoạt động");
        }
        return user;
    }

    private ResponseStatusException userNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy người dùng");
    }
}
