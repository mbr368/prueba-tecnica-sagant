package com.hub.notification.infrastructure.web.dto;

import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Priority;
import java.util.Map;
import java.util.UUID;

/**
 * Response payload for 202 Accepted as defined in NFR-08.
 * Fields: uuid, recipient, channel, subject, body, priority, metadata, statusUrl.
 */
public record NotificationResponse(
    UUID uuid,
    String recipient,
    String channel,
    String subject,
    String body,
    String priority,
    Map<String, String> metadata,
    String statusUrl
) {}
