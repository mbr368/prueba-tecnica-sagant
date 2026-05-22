package com.hub.notification.infrastructure.web.dto;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Priority;
import com.hub.notification.domain.Status;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record NotificationStatusResponse(
    UUID id,
    String recipient,
    String subject,
    String body,
    Priority priority,
    Channel channel,
    Status status,
    int currentAttempts,
    LocalDateTime createdAt,
    LocalDateTime updatedAt,
    List<DispatchAttemptDto> dispatches
) {}
