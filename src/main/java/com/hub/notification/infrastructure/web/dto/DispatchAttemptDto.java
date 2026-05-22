package com.hub.notification.infrastructure.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * DTO for a single dispatch attempt as returned in NotificationStatusResponse.
 * The 'type' field reflects the event direction (ENVIO / RECEPCION) per the PRD data dictionary.
 */
public record DispatchAttemptDto(
    UUID id,
    int attemptNumber,
    String type,
    String status,
    String errorMessage,
    LocalDateTime createdAt
) {}
