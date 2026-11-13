package org.vnwildlife.backend.user.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.user.entity.User;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByEmailIgnoreCase(String email);
}