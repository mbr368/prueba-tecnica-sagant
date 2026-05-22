package com.hub.notification.domain;

import java.time.LocalDateTime;

public class ApiKey {
    private final Long id;
    private final String encryptedKey;
    private final Role role;
    private final LocalDateTime createdAt;
    private final LocalDateTime expiresAt;

    public ApiKey(Long id, String encryptedKey, Role role, LocalDateTime createdAt, LocalDateTime expiresAt) {
        this.id = id;
        this.encryptedKey = encryptedKey;
        this.role = role;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public Long getId() {
        return id;
    }

    public String getEncryptedKey() {
        return encryptedKey;
    }

    public Role getRole() {
        return role;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }

    public boolean isExpired(LocalDateTime now) {
        return now.isAfter(expiresAt);
    }
}
