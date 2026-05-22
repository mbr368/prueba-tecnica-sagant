package com.hub.notification.infrastructure.persistence;

import com.hub.notification.domain.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface JpaApiKeyRepository extends JpaRepository<ApiKeyEntity, Long> {
    List<ApiKeyEntity> findByExpiresAtAfter(LocalDateTime now);
    boolean existsByRoleAndExpiresAtAfter(Role role, LocalDateTime now);
}
