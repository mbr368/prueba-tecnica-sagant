package com.hub.notification.infrastructure.web.dto;

import java.time.LocalDateTime;

/**
 * DTO de intento de despacho anidado en NotificationStatusResponse.
 * Definido en NFR-08 §4 del PRD.
 * Campos: dispatchDate, type, status, errorInfo.
 */
public record DispatchAttemptDto(
    LocalDateTime dispatchDate,
    String type,
    String status,
    String errorInfo
) {}
