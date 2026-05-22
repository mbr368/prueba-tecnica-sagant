package com.hub.notification.infrastructure.web.dto;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Contrato de respuesta para GET /api/v1/notifications/{uuid}.
 * Definido en NFR-08 §3 del PRD.
 * Campos: uuid, recipient, channel (String), subject, body, priority (String),
 * status (String), lastStatusAt, attempts.
 */
public record NotificationStatusResponse(
    UUID uuid,
    String recipient,
    String channel,
    String subject,
    String body,
    String priority,
    String status,
    LocalDateTime lastStatusAt,
    List<DispatchAttemptDto> attempts
) {}
