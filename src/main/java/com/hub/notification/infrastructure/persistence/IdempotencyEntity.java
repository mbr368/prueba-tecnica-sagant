package com.hub.notification.infrastructure.persistence;

import jakarta.persistence.*;
import org.springframework.data.domain.Persistable;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "IDEMPOTENCY")
public class IdempotencyEntity implements Persistable<String> {

    @Id
    @Column(name = "idempotency_key", nullable = false, unique = true)
    private String idempotencyKey;

    @Column(name = "request_uuid", nullable = false, unique = true)
    private UUID requestUuid;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public IdempotencyEntity() {}

    public IdempotencyEntity(String idempotencyKey, UUID requestUuid, LocalDateTime createdAt) {
        this.idempotencyKey = idempotencyKey;
        this.requestUuid = requestUuid;
        this.createdAt = createdAt;
    }

    @Override
    public String getId() {
        return idempotencyKey;
    }

    @Override
    public boolean isNew() {
        return true; // Force persist behavior on manually assigned primary keys
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public void setIdempotencyKey(String idempotencyKey) {
        this.idempotencyKey = idempotencyKey;
    }

    public UUID getRequestUuid() {
        return requestUuid;
    }

    public void setRequestUuid(UUID requestUuid) {
        this.requestUuid = requestUuid;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
