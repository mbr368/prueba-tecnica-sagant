package com.hub.notification.infrastructure.event;

import com.hub.notification.application.NotificationDispatcher;
import com.hub.notification.domain.Notification;
import com.hub.notification.domain.NotificationRepository;
import com.hub.notification.domain.Status;
import com.hub.notification.infrastructure.config.RetryPolicyConfig;
import com.hub.notification.infrastructure.persistence.DispatchAttemptEntity;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import com.hub.notification.infrastructure.persistence.NotificationEntity;
import com.hub.notification.infrastructure.sender.ChannelSender;
import com.hub.notification.infrastructure.monitoring.MetricsService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Component
public class AsyncNotificationDispatcher implements NotificationDispatcher {

    private static final Logger log = LoggerFactory.getLogger(AsyncNotificationDispatcher.class);

    private final NotificationRepository notificationRepository;
    private final JpaNotificationRepository jpaNotificationRepository;
    private final JpaDispatchAttemptRepository jpaDispatchAttemptRepository;
    private final TaskScheduler taskScheduler;
    private final List<ChannelSender> senders;
    private final MetricsService metricsService;
    private final RetryPolicyConfig retryPolicyConfig;

    public AsyncNotificationDispatcher(NotificationRepository notificationRepository,
                                       JpaNotificationRepository jpaNotificationRepository,
                                       JpaDispatchAttemptRepository jpaDispatchAttemptRepository,
                                       @Qualifier("notificationTaskScheduler") TaskScheduler taskScheduler,
                                       List<ChannelSender> senders,
                                       MetricsService metricsService,
                                       RetryPolicyConfig retryPolicyConfig) {
        this.notificationRepository = notificationRepository;
        this.jpaNotificationRepository = jpaNotificationRepository;
        this.jpaDispatchAttemptRepository = jpaDispatchAttemptRepository;
        this.taskScheduler = taskScheduler;
        this.senders = senders;
        this.metricsService = metricsService;
        this.retryPolicyConfig = retryPolicyConfig;
    }

    @Override
    public void dispatch(Notification notification) {
        log.info("Processing dispatch attempt for notification: {} [priority: {}, attempts: {}]", 
                 notification.getId(), notification.getPriority(), notification.getCurrentAttempts());

        // 1. Incrementar intento y actualizar a PROCESSING en base de datos
        notification.incrementAttempts();
        notification.updateStatus(Status.PROCESSING);
        notificationRepository.save(notification);

        NotificationEntity notificationEntity = jpaNotificationRepository.findById(notification.getId())
                .orElseThrow(() -> new IllegalStateException("Notification entity not found: " + notification.getId()));

        long startTime = System.currentTimeMillis();
        try {
            // 2. Intentar envío físico
            sendPhysical(notification);
            long duration = System.currentTimeMillis() - startTime;

            // 3. Si tiene éxito: marcar como SENT e insertar intento exitoso
            notification.updateStatus(Status.SENT);
            notificationRepository.save(notification);

            DispatchAttemptEntity attempt = new DispatchAttemptEntity(
                    UUID.randomUUID(),
                    notificationEntity,
                    notification.getCurrentAttempts(),
                    "ENVIO",
                    "SENT",
                    null,
                    LocalDateTime.now()
            );
            jpaDispatchAttemptRepository.save(attempt);
            log.info("Notification {} sent successfully on attempt {}", notification.getId(), notification.getCurrentAttempts());

            // Registrar métricas de éxito
            metricsService.recordDuration(notification.getChannel().name(), notification.getPriority().name(), duration);
            metricsService.recordAttempt(notification.getChannel().name(), notification.getPriority().name(), "SENT");
            updateActiveRetriesMetric();

        } catch (Exception e) {
            long duration = System.currentTimeMillis() - startTime;
            log.warn("Failed dispatch attempt {} for notification {}: {}", 
                     notification.getCurrentAttempts(), notification.getId(), e.getMessage());

            // 4. Si falla: registrar intento fallido
            String stackTrace = getStackTraceAsString(e);
            DispatchAttemptEntity attempt = new DispatchAttemptEntity(
                    UUID.randomUUID(),
                    notificationEntity,
                    notification.getCurrentAttempts(),
                    "ENVIO",
                    "FAIL",
                    stackTrace,
                    LocalDateTime.now()
            );
            jpaDispatchAttemptRepository.save(attempt);

            // Registrar métricas de fallo
            metricsService.recordDuration(notification.getChannel().name(), notification.getPriority().name(), duration);
            metricsService.recordAttempt(notification.getChannel().name(), notification.getPriority().name(), "FAIL");

            // 5. Verificar si se alcanzaron los reintentos máximos
            // Prioridad dinámica: metadata > application.properties (NFR-02)
            int maxAttempts = notification.getMaxRetries() != null ? notification.getMaxRetries() : retryPolicyConfig.getDefaultMaxAttempts();
            if (notification.getCurrentAttempts() >= maxAttempts) {
                log.error("Max retry attempts ({}) reached for notification {}. Marking as FAILED.",
                          maxAttempts, notification.getId());
                notification.updateStatus(Status.FAILED);
                notificationRepository.save(notification);
                updateActiveRetriesMetric();
            } else {
                // Programar reprogramación no bloqueante (NFR-02: prohibido Thread.sleep)
                int delaySeconds = notification.getRetryDelay() != null ? notification.getRetryDelay() : retryPolicyConfig.getDefaultDelaySeconds();
                LocalDateTime nextRun = LocalDateTime.now().plusSeconds(delaySeconds);
                Instant runInstant = nextRun.atZone(ZoneId.systemDefault()).toInstant();

                log.info("Rescheduling notification {} for retry in {} seconds (at {})",
                         notification.getId(), delaySeconds, nextRun);

                taskScheduler.schedule(() -> dispatch(notification), runInstant);
                updateActiveRetriesMetric();
            }
        }
    }

    private void updateActiveRetriesMetric() {
        try {
            long activeCount = jpaNotificationRepository.countByStatus(Status.PROCESSING);
            metricsService.recordActiveRetries((int) activeCount);
        } catch (Exception e) {
            log.warn("Failed to update active retries metric: {}", e.getMessage());
        }
    }

    private void sendPhysical(Notification notification) {
        ChannelSender sender = senders.stream()
                .filter(s -> s.supports(notification.getChannel()))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No sender found for channel: " + notification.getChannel()));
        sender.send(notification);
    }

    private String getStackTraceAsString(Throwable t) {
        StringWriter sw = new StringWriter();
        PrintWriter pw = new PrintWriter(sw);
        t.printStackTrace(pw);
        return sw.toString();
    }
}
