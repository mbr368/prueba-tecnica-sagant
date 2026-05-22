package com.hub.notification.infrastructure.web;

import com.hub.notification.application.IngressNotificationUseCase;
import com.hub.notification.domain.Notification;
import com.hub.notification.domain.NotificationRepository;
import com.hub.notification.domain.exception.NotificationNotFoundException;
import com.hub.notification.infrastructure.web.dto.NotificationRequest;
import com.hub.notification.infrastructure.web.dto.NotificationResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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
    private final com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository jpaDispatchAttemptRepository;

    public NotificationController(IngressNotificationUseCase ingressNotificationUseCase,
                                  NotificationRepository notificationRepository,
                                  com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository jpaDispatchAttemptRepository) {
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
        Notification notification = new Notification(
                request.recipient(),
                request.subject(),
                request.body(),
                request.priority(),
                request.channel(),
                request.metadata()
        );

        // Ingesta transaccional con control atómico de idempotencia concurrente
        UUID notificationId = ingressNotificationUseCase.ingress(notification, idempotencyKey);

        // Recuperamos la notificación guardada (ya sea la nueva o la ganadora concurrente)
        Notification processedNotification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new IllegalStateException("Notification not found after ingress operation: " + notificationId));

        // Construcción HATEOAS del enlace de consulta de estado
        String statusUrl = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/notifications/{id}")
                .buildAndExpand(processedNotification.getId())
                .toUriString();

        NotificationResponse response = new NotificationResponse(
                processedNotification.getId(),
                processedNotification.getRecipient(),
                processedNotification.getPriority(),
                processedNotification.getChannel(),
                processedNotification.getStatus(),
                statusUrl,
                processedNotification.getCreatedAt()
        );

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(response);
    }

    @GetMapping("/{id}")
    public ResponseEntity<com.hub.notification.infrastructure.web.dto.NotificationStatusResponse> getNotificationStatus(
            @PathVariable("id") UUID id,
            HttpServletRequest httpRequest) {

        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException("Notification not found with ID: " + id));

        List<com.hub.notification.infrastructure.persistence.DispatchAttemptEntity> attempts =
                jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(id);

        List<com.hub.notification.infrastructure.web.dto.DispatchAttemptDto> dispatches = attempts.stream()
                .map(a -> new com.hub.notification.infrastructure.web.dto.DispatchAttemptDto(
                        a.getId(),
                        a.getAttemptNumber(),
                        a.getType(),
                        a.getStatus(),
                        a.getErrorMessage(),
                        a.getCreatedAt()
                ))
                .toList();

        com.hub.notification.infrastructure.web.dto.NotificationStatusResponse response = 
                new com.hub.notification.infrastructure.web.dto.NotificationStatusResponse(
                        notification.getId(),
                        notification.getRecipient(),
                        notification.getSubject(),
                        notification.getBody(),
                        notification.getPriority(),
                        notification.getChannel(),
                        notification.getStatus(),
                        notification.getCurrentAttempts(),
                        notification.getCreatedAt(),
                        notification.getUpdatedAt(),
                        dispatches
                );

        return ResponseEntity.ok(response);
    }
}

