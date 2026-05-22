package com.hub.notification.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.Map;

/**
 * Contrato de entrada para POST /api/v1/notifications.
 * Definido en NFR-08 §1 del PRD.
 * Nivel 1: validación sintáctica con Jakarta Validation (String + @Pattern).
 * Los enums Channel y Priority NO se usan aquí para permitir mensajes de error
 * semánticamente correctos en lugar de errores internos de Jackson en caso de
 * valores inválidos.
 */
public record NotificationRequest(
    @NotBlank(message = "El destinatario ('recipient') es obligatorio")
    String recipient,

    @NotBlank(message = "El canal de despacho ('channel') es obligatorio")
    @Pattern(regexp = "^(LOG|EMAIL|SERVICE)$",
             message = "El canal debe ser LOG, EMAIL o SERVICE")
    String channel,

    @NotBlank(message = "El asunto ('subject') es obligatorio")
    String subject,

    @NotBlank(message = "El cuerpo de la notificación es obligatorio")
    String body,

    @NotBlank(message = "La prioridad ('priority') es obligatoria")
    @Pattern(regexp = "^(LOW|MEDIUM|HIGH)$",
             message = "La prioridad debe ser LOW, MEDIUM o HIGH")
    String priority,

    Map<String, String> metadata
) {}
