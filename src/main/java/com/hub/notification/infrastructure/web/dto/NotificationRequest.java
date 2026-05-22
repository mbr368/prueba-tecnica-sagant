package com.hub.notification.infrastructure.web.dto;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Priority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.Map;

public record NotificationRequest(
    @NotBlank(message = "Recipient is mandatory")
    String recipient,

    @NotBlank(message = "Subject is mandatory")
    String subject,

    @NotBlank(message = "Body is mandatory")
    String body,

    @NotNull(message = "Priority is mandatory")
    Priority priority,

    @NotNull(message = "Channel is mandatory")
    Channel channel,

    Map<String, String> metadata
) {}
