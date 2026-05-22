package com.hub.notification.application;

import com.hub.notification.domain.Notification;
import com.hub.notification.domain.NotificationRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service
public class IngressNotificationUseCase {

    private final NotificationRepository notificationRepository;
    private final TransactionalIngressService transactionalIngressService;

    public IngressNotificationUseCase(NotificationRepository notificationRepository,
                                      TransactionalIngressService transactionalIngressService) {
        this.notificationRepository = notificationRepository;
        this.transactionalIngressService = transactionalIngressService;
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
            return transactionalIngressService.save(notification, null);
        }

        // 1. Chequeo optimista no concurrente
        Optional<UUID> existingId = notificationRepository.findNotificationIdByIdempotencyKey(idempotencyKey);
        if (existingId.isPresent()) {
            return existingId.get();
        }

        // 2. Intento de persistencia atómica concurrente
        try {
            return transactionalIngressService.save(notification, idempotencyKey);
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
}
