package com.hub.notification.infrastructure.persistence;

import com.hub.notification.domain.ApiKey;
import com.hub.notification.domain.ApiKeyRepository;
import com.hub.notification.domain.Role;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class ApiKeyRepositoryAdapter implements ApiKeyRepository {

    private final JpaApiKeyRepository jpaRepository;

    public ApiKeyRepositoryAdapter(JpaApiKeyRepository jpaRepository) {
        this.jpaRepository = jpaRepository;
    }

    @Override
    public ApiKey save(ApiKey apiKey) {
        ApiKeyEntity entity = new ApiKeyEntity(
            apiKey.getId(),
            apiKey.getEncryptedKey(),
            apiKey.getRole(),
            apiKey.getCreatedAt(),
            apiKey.getExpiresAt()
        );
        ApiKeyEntity saved = jpaRepository.save(entity);
        return new ApiKey(
            saved.getId(),
            saved.getEncryptedKey(),
            saved.getRole(),
            saved.getCreatedAt(),
            saved.getExpiresAt()
        );
    }

    @Override
    public List<ApiKey> findActiveKeys(LocalDateTime now) {
        return jpaRepository.findByExpiresAtAfter(now).stream()
            .map(entity -> new ApiKey(
                entity.getId(),
                entity.getEncryptedKey(),
                entity.getRole(),
                entity.getCreatedAt(),
                entity.getExpiresAt()
            ))
            .collect(Collectors.toList());
    }

    @Override
    public boolean hasActiveAdminKey(LocalDateTime now) {
        return jpaRepository.existsByRoleAndExpiresAtAfter(Role.ADMIN, now);
    }
}
