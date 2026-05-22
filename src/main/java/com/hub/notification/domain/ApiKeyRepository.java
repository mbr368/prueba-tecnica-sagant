package com.hub.notification.domain;

import java.time.LocalDateTime;
import java.util.List;

public interface ApiKeyRepository {
    ApiKey save(ApiKey apiKey);
    List<ApiKey> findActiveKeys(LocalDateTime now);
    boolean hasActiveAdminKey(LocalDateTime now);
}
