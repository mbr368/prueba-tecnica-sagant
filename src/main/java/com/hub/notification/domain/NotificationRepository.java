package com.hub.notification.domain;

import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository {
    Notification save(Notification notification);
    Optional<Notification> findById(UUID id);
    void saveIdempotency(String idempotencyKey, UUID notificationId);
    Optional<UUID> findNotificationIdByIdempotencyKey(String idempotencyKey);
}
