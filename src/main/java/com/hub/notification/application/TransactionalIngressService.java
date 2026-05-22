package com.hub.notification.application;

import com.hub.notification.domain.Notification;
import com.hub.notification.domain.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
class TransactionalIngressService {

    private final NotificationRepository notificationRepository;

    public TransactionalIngressService(NotificationRepository notificationRepository) {
        this.notificationRepository = notificationRepository;
    }

    @Transactional
    public UUID save(Notification notification, String idempotencyKey) {
        notificationRepository.save(notification);
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            notificationRepository.saveIdempotency(idempotencyKey, notification.getId());
        }
        return notification.getId();
    }
}
