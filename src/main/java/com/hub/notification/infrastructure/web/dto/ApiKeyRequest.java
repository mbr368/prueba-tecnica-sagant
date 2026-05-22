package com.hub.notification.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ApiKeyRequest(
    @NotBlank(message = "El rol ('role') es obligatorio")
    @Pattern(regexp = "^(ADMIN|NOTIFICATION)$", message = "El rol debe ser ADMIN o NOTIFICATION")
    String role
) {}
