package com.hub.notification.infrastructure.web;

import com.hub.notification.application.IngressNotificationUseCase;
import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Notification;
import com.hub.notification.domain.Priority;
import com.hub.notification.domain.NotificationRepository;
import com.hub.notification.domain.exception.NotificationNotFoundException;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.web.dto.DispatchAttemptDto;
import com.hub.notification.infrastructure.web.dto.NotificationRequest;
import com.hub.notification.infrastructure.web.dto.NotificationResponse;
import com.hub.notification.infrastructure.web.dto.NotificationStatusResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final IngressNotificationUseCase ingressNotificationUseCase;
    private final NotificationRepository notificationRepository;
    private final JpaDispatchAttemptRepository jpaDispatchAttemptRepository;

    public NotificationController(IngressNotificationUseCase ingressNotificationUseCase,
                                  NotificationRepository notificationRepository,
                                  JpaDispatchAttemptRepository jpaDispatchAttemptRepository) {
        this.ingressNotificationUseCase = ingressNotificationUseCase;
        this.notificationRepository = notificationRepository;
        this.jpaDispatchAttemptRepository = jpaDispatchAttemptRepository;
    }

    @PostMapping
    public ResponseEntity<NotificationResponse> ingressNotification(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody NotificationRequest request,
            HttpServletRequest httpRequest) {

        // Construcción y validación semántica Nivel 2 en el constructor de dominio
        // channel y priority llegan como String (validados por @Pattern en Nivel 1),
        // se parsean a enum antes de pasar al dominio.
        Notification notification = new Notification(
                request.recipient(),
                request.subject(),
                request.body(),
                Priority.valueOf(request.priority()),  // String → enum (garantizado por @Pattern)
                Channel.valueOf(request.channel()),    // String → enum (garantizado por @Pattern)
                request.metadata()
        );

        // NFR-05: Inyectar traceId (uuid) e idempotencyKey en el MDC del hilo HTTP
        // El MdcTaskDecorator los copiará al hilo worker antes de iniciar el despacho
        MDC.put("traceId", notification.getId().toString());
        if (idempotencyKey != null && !idempotencyKey.isBlank()) {
            MDC.put("idempotencyKey", idempotencyKey);
        }

        try {
            // Ingesta transaccional con control atómico de idempotencia concurrente
            UUID notificationId = ingressNotificationUseCase.ingress(notification, idempotencyKey);

            // Recuperamos la notificación guardada (ya sea la nueva o la ganadora concurrente)
            Notification processedNotification = notificationRepository.findById(notificationId)
                    .orElseThrow(() -> new IllegalStateException("Notification not found after ingress operation: " + notificationId));

            // Actualiza traceId con el UUID real (puede diferir si hubo colisión de idempotencia)
            MDC.put("traceId", processedNotification.getId().toString());

            // Construcción HATEOAS del enlace de consulta de estado
            String statusUrl = ServletUriComponentsBuilder.fromCurrentContextPath()
                    .path("/api/v1/notifications/{id}")
                    .buildAndExpand(processedNotification.getId())
                    .toUriString();

            NotificationResponse response = new NotificationResponse(
                    processedNotification.getId(),
                    processedNotification.getRecipient(),
                    processedNotification.getChannel().name(),
                    processedNotification.getSubject(),
                    processedNotification.getBody(),
                    processedNotification.getPriority().name(),
                    processedNotification.getMetadata(),
                    statusUrl
            );

            return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
        } finally {
            // Limpiamos el MDC al finalizar el hilo HTTP para evitar fugas de contexto en thread pools
            MDC.remove("traceId");
            MDC.remove("idempotencyKey");
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<NotificationStatusResponse> getNotificationStatus(
            @PathVariable("id") UUID id,
            HttpServletRequest httpRequest) {

        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException("Notification not found with ID: " + id));

        List<com.hub.notification.infrastructure.persistence.DispatchAttemptEntity> attempts =
                jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(id);

        List<DispatchAttemptDto> dispatches = attempts.stream()
                .map(a -> new DispatchAttemptDto(
                        a.getCreatedAt(),    // → dispatchDate
                        a.getType(),         // → type
                        a.getStatus(),       // → status
                        a.getErrorMessage()  // → errorInfo
                ))
                .toList();

        NotificationStatusResponse response = new NotificationStatusResponse(
                notification.getId(),              // uuid
                notification.getRecipient(),       // recipient
                notification.getChannel().name(),  // channel  → String
                notification.getSubject(),         // subject
                notification.getBody(),            // body
                notification.getPriority().name(), // priority → String
                notification.getStatus().name(),   // status   → String
                notification.getUpdatedAt(),       // lastStatusAt (updatedAt = último cambio de estado)
                dispatches                         // attempts
        );

        return ResponseEntity.ok(response);
    }
}
