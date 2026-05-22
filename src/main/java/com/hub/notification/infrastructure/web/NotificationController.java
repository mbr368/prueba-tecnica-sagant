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

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final IngressNotificationUseCase ingressNotificationUseCase;
    private final NotificationRepository notificationRepository;

    public NotificationController(IngressNotificationUseCase ingressNotificationUseCase,
                                  NotificationRepository notificationRepository) {
        this.ingressNotificationUseCase = ingressNotificationUseCase;
        this.notificationRepository = notificationRepository;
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
    public ResponseEntity<NotificationResponse> getNotificationStatus(
            @PathVariable("id") UUID id,
            HttpServletRequest httpRequest) {

        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new NotificationNotFoundException("Notification not found with ID: " + id));

        String statusUrl = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/notifications/{id}")
                .buildAndExpand(notification.getId())
                .toUriString();

        NotificationResponse response = new NotificationResponse(
                notification.getId(),
                notification.getRecipient(),
                notification.getPriority(),
                notification.getChannel(),
                notification.getStatus(),
                statusUrl,
                notification.getCreatedAt()
        );

        return ResponseEntity.ok(response);
    }
}
