package org.vnwildlife.backend.auth.service;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "auth_refresh_sessions")
public class RefreshSession {
    @Id
    UUID id;
    UUID userId;
    int tokenVersion;
    String secretHash;
    Instant expiresAt;

    protected RefreshSession() {}

    RefreshSession(UUID id, UUID userId, int tokenVersion, Instant expiresAt) {
        this.id = id;
        this.userId = userId;
        this.tokenVersion = tokenVersion;
        this.expiresAt = expiresAt;
    }
}
