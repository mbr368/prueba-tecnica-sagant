package com.hub.notification.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface JpaIdempotencyRepository extends JpaRepository<IdempotencyEntity, String> {
    Optional<IdempotencyEntity> findByIdempotencyKey(String idempotencyKey);
}
