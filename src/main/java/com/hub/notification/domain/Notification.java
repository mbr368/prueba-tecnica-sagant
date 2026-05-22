package com.hub.notification.domain;

import com.hub.notification.domain.exception.InvalidNotificationException;
import com.hub.notification.domain.exception.InvalidNotificationMetadataException;
import com.hub.notification.domain.exception.InvalidRecipientFormatException;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

public class Notification {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}$");

    private final UUID id;
    private final String recipient;
    private final String subject;
    private final String body;
    private final Priority priority;
    private final Channel channel;
    private Status status;
    private final Map<String, String> metadata;
    private int currentAttempts;
    private final Integer maxRetries;
    private final Integer retryDelay;
    private final LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Notification(UUID id, String recipient, String subject, String body, 
                        Priority priority, Channel channel, Status status, 
                        Map<String, String> metadata, int currentAttempts,
                        Integer maxRetries, Integer retryDelay,
                        LocalDateTime createdAt, LocalDateTime updatedAt) {
        
        // Asignación de ID por defecto si no se provee
        this.id = id != null ? id : UUID.randomUUID();
        
        // Validaciones sintácticas básicas redundantes de negocio
        if (channel == null) {
            throw new InvalidNotificationException("Channel cannot be null");
        }
        if (priority == null) {
            throw new InvalidNotificationException("Priority cannot be null");
        }
        if (recipient == null || recipient.isBlank()) {
            throw new InvalidRecipientFormatException("Recipient cannot be blank");
        }
        if (subject == null || subject.isBlank()) {
            throw new InvalidNotificationException("Subject cannot be blank");
        }
        if (body == null || body.isBlank()) {
            throw new InvalidNotificationException("Body cannot be blank");
        }

        this.recipient = recipient.trim();
        this.subject = subject.trim();
        this.body = body.trim();
        this.priority = priority;
        this.channel = channel;
        this.status = status != null ? status : Status.RECEIVED;
        this.metadata = metadata != null ? new HashMap<>(metadata) : new HashMap<>();
        this.currentAttempts = currentAttempts;
        
        if (maxRetries != null) {
            this.maxRetries = maxRetries;
        } else if (this.metadata.containsKey("max_attempts")) {
            this.maxRetries = Integer.parseInt(this.metadata.get("max_attempts"));
        } else {
            this.maxRetries = null;
        }

        if (retryDelay != null) {
            this.retryDelay = retryDelay;
        } else if (this.metadata.containsKey("retry_delay")) {
            this.retryDelay = Integer.parseInt(this.metadata.get("retry_delay"));
        } else {
            this.retryDelay = null;
        }

        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
        this.updatedAt = updatedAt != null ? updatedAt : LocalDateTime.now();

        // Validaciones Semánticas (Nivel 2) basadas en el canal
        validateNivel2Rules();
    }

    // Constructor simplificado para la ingesta inicial
    public Notification(String recipient, String subject, String body, 
                        Priority priority, Channel channel, Map<String, String> metadata) {
        this(null, recipient, subject, body, priority, channel, Status.RECEIVED, metadata, 0, null, null, null, null);
    }

    private void validateNivel2Rules() {
        // 1. Validaciones específicas del recipient según canal
        switch (this.channel) {
            case EMAIL:
                if (!EMAIL_PATTERN.matcher(this.recipient).matches()) {
                    throw new InvalidRecipientFormatException("Recipient must be a valid email address for EMAIL channel");
                }
                break;
            case SERVICE:
                validateUrl(this.recipient, "Recipient URL");
                validateServiceMetadata();
                break;
            case LOG:
                // Cualquier cadena no vacía es válida (ya validada en constructor)
                break;
        }

        // 2. Validación de reintentos (max_attempts y retry_delay) si existen en metadata
        validateRetryMetadata();
    }

    private void validateUrl(String url, String fieldName) {
        if (url == null || url.isBlank()) {
            throw new InvalidRecipientFormatException(fieldName + " cannot be blank");
        }
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                throw new InvalidRecipientFormatException(fieldName + " must use http or https protocol");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new InvalidRecipientFormatException(fieldName + " must contain a valid host");
            }
        } catch (Exception e) {
            throw new InvalidRecipientFormatException(fieldName + " has an invalid URL format: " + e.getMessage());
        }
    }

    private void validateServiceMetadata() {
        if (this.metadata.isEmpty()) {
            throw new InvalidNotificationMetadataException("Metadata is mandatory for SERVICE channel");
        }

        // Validar 'service'
        String service = this.metadata.get("service");
        if (service == null || service.isBlank()) {
            throw new InvalidNotificationMetadataException("Metadata must contain 'service' key for SERVICE channel");
        }
        if (!"WHATSAPP".equals(service) && !"TELEGRAM".equals(service)) {
            throw new InvalidNotificationMetadataException("Metadata 'service' must be strictly 'WHATSAPP' or 'TELEGRAM' in uppercase");
        }

        // Validar 'apikey'
        String apiKey = this.metadata.get("apikey");
        if (apiKey == null || apiKey.isBlank()) {
            throw new InvalidNotificationMetadataException("Metadata must contain a non-blank 'apikey' key for SERVICE channel");
        }

        // Validar 'url'
        String url = this.metadata.get("url");
        if (url == null || url.isBlank()) {
            throw new InvalidNotificationMetadataException("Metadata must contain 'url' key for SERVICE channel");
        }
        validateUrl(url, "Metadata URL");
    }

    private void validateRetryMetadata() {
        if (this.metadata.containsKey("max_attempts")) {
            String maxAttemptsStr = this.metadata.get("max_attempts");
            try {
                int maxAttempts = Integer.parseInt(maxAttemptsStr);
                if (maxAttempts < 0 || maxAttempts > 10) {
                    throw new InvalidNotificationMetadataException("Metadata 'max_attempts' must be between 0 and 10");
                }
            } catch (NumberFormatException e) {
                throw new InvalidNotificationMetadataException("Metadata 'max_attempts' must be a valid integer");
            }
        }

        if (this.metadata.containsKey("retry_delay")) {
            String retryDelayStr = this.metadata.get("retry_delay");
            try {
                int retryDelay = Integer.parseInt(retryDelayStr);
                if (retryDelay < 0 || retryDelay > 2700) {
                    throw new InvalidNotificationMetadataException("Metadata 'retry_delay' must be between 0 and 2700 seconds");
                }
            } catch (NumberFormatException e) {
                throw new InvalidNotificationMetadataException("Metadata 'retry_delay' must be a valid integer");
            }
        }
    }

    // Getters y métodos de negocio para transiciones de estado
    public UUID getId() {
        return id;
    }

    public String getRecipient() {
        return recipient;
    }

    public String getSubject() {
        return subject;
    }

    public String getBody() {
        return body;
    }

    public Priority getPriority() {
        return priority;
    }

    public Channel getChannel() {
        return channel;
    }

    public Status getStatus() {
        return status;
    }

    public Map<String, String> getMetadata() {
        return Collections.unmodifiableMap(metadata);
    }

    public int getCurrentAttempts() {
        return currentAttempts;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void incrementAttempts() {
        this.currentAttempts++;
        this.updatedAt = LocalDateTime.now();
    }

    public void updateStatus(Status status) {
        if (status == null) {
            throw new IllegalArgumentException("Status cannot be null");
        }
        this.status = status;
        this.updatedAt = LocalDateTime.now();
    }

    public Integer getMaxRetries() {
        return maxRetries;
    }

    public Integer getRetryDelay() {
        return retryDelay;
    }
}
