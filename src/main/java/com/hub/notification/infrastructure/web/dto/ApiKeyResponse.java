package com.hub.notification.infrastructure.web.dto;

import java.time.LocalDateTime;

public record ApiKeyResponse(
    String rawApiKey,
    String role,
    LocalDateTime createdAt,
    LocalDateTime expiresAt
) {}
