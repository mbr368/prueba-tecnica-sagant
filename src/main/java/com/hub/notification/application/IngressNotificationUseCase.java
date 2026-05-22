package com.hub.notification.application;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;
import com.hub.notification.domain.NotificationRepository;
import com.hub.notification.infrastructure.monitoring.MetricsService;
import com.hub.notification.infrastructure.sender.LogSenderAdapter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class IngressNotificationUseCase {

    private final NotificationRepository notificationRepository;
    private final TransactionalIngressService transactionalIngressService;
    private final NotificationQueuePort notificationQueuePort;
    private final MetricsService metricsService;

    public IngressNotificationUseCase(NotificationRepository notificationRepository,
                                      TransactionalIngressService transactionalIngressService,
                                      NotificationQueuePort notificationQueuePort,
                                      MetricsService metricsService) {
        this.notificationRepository = notificationRepository;
        this.transactionalIngressService = transactionalIngressService;
        this.notificationQueuePort = notificationQueuePort;
        this.metricsService = metricsService;
    }

    /**
     * Procesa la ingesta de una notificación con soporte de idempotencia concurrente y atómica.
     *
     * @param notification la notificación a ingresar (ya validada en dominio)
     * @param idempotencyKey la llave de idempotencia (opcional)
     * @return el UUID asignado a la notificación ingresada (o a la ya preexistente)
     */
    public UUID ingress(Notification notification, String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            UUID savedId = transactionalIngressService.save(notification, null);
            metricsService.recordReceived(notification.getChannel().name(), notification.getPriority().name());
            // NFR-03 Flujo B: registrar evento RECEIVED en el audit log para canal LOG
            auditReceivedIfLogChannel(notification);
            notificationQueuePort.enqueue(notification);
            return savedId;
        }

        // 1. Chequeo optimista no concurrente
        Optional<UUID> existingId = notificationRepository.findNotificationIdByIdempotencyKey(idempotencyKey);
        if (existingId.isPresent()) {
            return existingId.get();
        }

        // 2. Intento de persistencia atómica concurrente
        try {
            UUID savedId = transactionalIngressService.save(notification, idempotencyKey);
            // Solo encolamos si guardamos exitosamente en esta ejecución
            metricsService.recordReceived(notification.getChannel().name(), notification.getPriority().name());
            // NFR-03 Flujo B: registrar evento RECEIVED en el audit log para canal LOG
            auditReceivedIfLogChannel(notification);
            notificationQueuePort.enqueue(notification);
            return savedId;
        } catch (DataIntegrityViolationException e) {
            // Colisión concurrente: el otro hilo ganó la inserción en el mismo instante.
            // Esta transacción falló y se aplicó rollback automático.
            // Al estar fuera de la frontera transaccional de TransactionalIngressService,
            // podemos realizar una nueva consulta limpia para retornar el UUID del hilo ganador.
            return notificationRepository.findNotificationIdByIdempotencyKey(idempotencyKey)
                    .orElseThrow(() -> new IllegalStateException(
                            "Concurrency collision on idempotency key occurred, but winning UUID could not be retrieved", e));
        }
    }

    /**
     * Emite el evento RECEIVED del ciclo de vida de auditoría (NFR-03, Flujo B)
     * únicamente para notificaciones del canal LOG.
     */
    private void auditReceivedIfLogChannel(Notification notification) {
        if (Channel.LOG == notification.getChannel()) {
            LogSenderAdapter.auditReceived(notification);
        }
    }
}
