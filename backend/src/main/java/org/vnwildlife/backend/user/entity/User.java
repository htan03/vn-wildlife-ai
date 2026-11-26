package org.vnwildlife.backend.user.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;

import java.time.Instant;
import java.util.UUID;

@Entity
// Chỉ ghi cột vừa đổi để sửa tên hoặc trạng thái cùng lúc không ghi đè avatar.
@DynamicUpdate
@Table(name = "users", schema = "public")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "avatar_image_key", length = 80)
    private String avatarImageKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role = UserRole.USER;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected User() {
    }

    public User(String email, String passwordHash, String displayName) {
        this.email = email;
        this.passwordHash = passwordHash;
        this.displayName = displayName;
    }

    @PrePersist
    protected void beforeInsert() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getAvatarImageKey() {
        return avatarImageKey;
    }

    public void changeAvatar(String avatarImageKey) {
        this.avatarImageKey = avatarImageKey;
    }

    public void updateProfile(String displayName, String email) {
        changeDisplayName(displayName);
        this.email = email;
    }

    public void changeDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public void changeStatus(UserStatus status) {
        this.status = status;
    }

    public UserRole getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
