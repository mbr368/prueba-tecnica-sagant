package com.hub.notification.infrastructure.web.dto;

import java.time.LocalDateTime;
import java.util.UUID;

public record DispatchAttemptDto(
    UUID id,
    int attemptNumber,
    String status,
    String errorMessage,
    LocalDateTime createdAt
) {}
