package org.vnwildlife.backend.user.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import org.vnwildlife.backend.user.entity.User;
import org.vnwildlife.backend.user.enums.UserRole;
import org.vnwildlife.backend.user.enums.UserStatus;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCaseAndIdNot(String email, UUID id);

    // Hai lần đổi ảnh cùng lúc phải đọc tuần tự để dọn đúng ảnh cũ.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForAvatarUpdate(@Param("id") UUID id);

    // Khóa dòng người gửi khi duyệt đóng góp: các lần duyệt của cùng một người gửi phải lần lượt (REQ-19).
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findByIdForApproval(@Param("id") UUID id);

    @Query("""
            select u from User u
            where (:keyword is null or lower(u.displayName) like :keyword escape '!'
                or lower(u.email) like :keyword escape '!')
                and (:role is null or u.role = :role)
                and (:status is null or u.status = :status)
            """)
    Page<User> search(@Param("keyword") String keyword, @Param("role") UserRole role,
                      @Param("status") UserStatus status, Pageable pageable);
}
