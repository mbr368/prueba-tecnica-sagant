package com.hub.notification.infrastructure.bootstrap;

import com.hub.notification.application.NotificationQueuePort;
import com.hub.notification.domain.Notification;
import com.hub.notification.domain.NotificationRepository;
import com.hub.notification.domain.Status;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import com.hub.notification.infrastructure.persistence.NotificationEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import java.util.List;

@Component
public class ApplicationCrashRecovery {

    private static final Logger log = LoggerFactory.getLogger(ApplicationCrashRecovery.class);

    private final JpaNotificationRepository jpaNotificationRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationQueuePort notificationQueuePort;

    public ApplicationCrashRecovery(JpaNotificationRepository jpaNotificationRepository,
                                      NotificationRepository notificationRepository,
                                      NotificationQueuePort notificationQueuePort) {
        this.jpaNotificationRepository = jpaNotificationRepository;
        this.notificationRepository = notificationRepository;
        this.notificationQueuePort = notificationQueuePort;
    }

    /**
     * Escucha el arranque exitoso de la aplicación y recupera de manera asíncrona
     * las notificaciones huérfanas en estado RECEIVED o PROCESSING.
     */
    @EventListener(ApplicationReadyEvent.class)
    @Async("notificationTaskExecutor")
    public void recoverOrphanedNotifications() {
        log.info("Starting Crash Recovery process to scan for orphaned notifications...");

        List<NotificationEntity> orphanedEntities = jpaNotificationRepository.findByStatusIn(
                List.of(Status.RECEIVED, Status.PROCESSING)
        );

        if (orphanedEntities.isEmpty()) {
            log.info("No orphaned notifications found in base database. Recovery finished.");
            return;
        }

        log.warn("Found {} orphaned notifications! Re-enqueueing them for dispatch...", orphanedEntities.size());

        int successCount = 0;
        for (NotificationEntity entity : orphanedEntities) {
            try {
                // Recuperamos y convertimos a dominio usando el puerto limpio
                Notification notification = notificationRepository.findById(entity.getId())
                        .orElse(null);

                if (notification != null) {
                    notificationQueuePort.enqueue(notification);
                    successCount++;
                }
            } catch (Exception e) {
                log.error("Failed to recover and re-enqueue notification ID: {}. Error: {}", entity.getId(), e.getMessage());
            }
        }

        log.info("Recovery scan completed. Successfully re-enqueued {}/{} orphaned notifications.", 
                 successCount, orphanedEntities.size());
    }
}
