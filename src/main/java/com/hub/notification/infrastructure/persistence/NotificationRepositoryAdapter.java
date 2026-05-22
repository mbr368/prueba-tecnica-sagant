package com.hub.notification.infrastructure.persistence;

import com.hub.notification.domain.Notification;
import com.hub.notification.domain.NotificationRepository;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

@Component
public class NotificationRepositoryAdapter implements NotificationRepository {

    private final JpaNotificationRepository jpaNotificationRepository;
    private final JpaIdempotencyRepository jpaIdempotencyRepository;

    public NotificationRepositoryAdapter(JpaNotificationRepository jpaNotificationRepository,
                                         JpaIdempotencyRepository jpaIdempotencyRepository) {
        this.jpaNotificationRepository = jpaNotificationRepository;
        this.jpaIdempotencyRepository = jpaIdempotencyRepository;
    }

    @Override
    public Notification save(Notification notification) {
        NotificationEntity entity = toEntity(notification);
        NotificationEntity savedEntity = jpaNotificationRepository.save(entity);
        return toDomain(savedEntity);
    }

    @Override
    public Optional<Notification> findById(UUID id) {
        return jpaNotificationRepository.findById(id).map(this::toDomain);
    }

    @Override
    public void saveIdempotency(String idempotencyKey, UUID notificationId) {
        IdempotencyEntity entity = new IdempotencyEntity(idempotencyKey, notificationId, LocalDateTime.now());
        jpaIdempotencyRepository.saveAndFlush(entity);
    }

    @Override
    public Optional<UUID> findNotificationIdByIdempotencyKey(String idempotencyKey) {
        return jpaIdempotencyRepository.findById(idempotencyKey)
                .map(IdempotencyEntity::getNotificationId);
    }

    private NotificationEntity toEntity(Notification domain) {
        return new NotificationEntity(
                domain.getId(),
                domain.getRecipient(),
                domain.getSubject(),
                domain.getBody(),
                domain.getPriority(),
                domain.getChannel(),
                domain.getStatus(),
                domain.getMetadata(),
                domain.getCurrentAttempts(),
                domain.getMaxRetries(),
                domain.getRetryDelay(),
                domain.getCreatedAt(),
                domain.getUpdatedAt()
        );
    }

    private Notification toDomain(NotificationEntity entity) {
        return new Notification(
                entity.getId(),
                entity.getRecipient(),
                entity.getSubject(),
                entity.getBody(),
                entity.getPriority(),
                entity.getChannel(),
                entity.getStatus(),
                entity.getMetadata(),
                entity.getCurrentAttempts(),
                entity.getMaxRetries(),
                entity.getRetryDelay(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
