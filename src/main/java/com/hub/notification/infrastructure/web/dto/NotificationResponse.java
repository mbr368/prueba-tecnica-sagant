package com.hub.notification.infrastructure.web.dto;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Priority;
import com.hub.notification.domain.Status;
import java.time.LocalDateTime;
import java.util.UUID;

public record NotificationResponse(
    UUID id,
    String recipient,
    Priority priority,
    Channel channel,
    Status status,
    String statusUrl,
    LocalDateTime createdAt
) {}
