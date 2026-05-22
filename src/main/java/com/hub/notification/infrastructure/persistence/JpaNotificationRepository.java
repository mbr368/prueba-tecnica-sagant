package com.hub.notification.infrastructure.persistence;

import com.hub.notification.domain.Status;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface JpaNotificationRepository extends JpaRepository<NotificationEntity, UUID> {
    List<NotificationEntity> findByStatusIn(List<Status> statuses);
    long countByStatus(Status status);
}

