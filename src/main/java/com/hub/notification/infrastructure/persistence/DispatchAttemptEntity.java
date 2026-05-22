package com.hub.notification.infrastructure.persistence;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Represents a single dispatch attempt for a notification (DISPATCHES table).
 *
 * The 'type' field tracks the event direction per the PRD data dictionary:
 *   - ENVIO     = outbound send attempt to the external system/email/log
 *   - RECEPCION = acknowledgment received from the external system (future use)
 */
@Entity
@Table(name = "DISPATCHES")
public class DispatchAttemptEntity {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "notification_id", nullable = false)
    private NotificationEntity notification;

    @Column(name = "attempt_number", nullable = false)
    private int attemptNumber;

    /** Event direction: ENVIO (outbound) or RECEPCION (inbound ack). */
    @Column(name = "type", nullable = false)
    private String type;

    @Column(name = "status", nullable = false)
    private String status;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public DispatchAttemptEntity() {}

    public DispatchAttemptEntity(UUID id, NotificationEntity notification, int attemptNumber,
                                 String type, String status, String errorMessage, LocalDateTime createdAt) {
        this.id = id != null ? id : UUID.randomUUID();
        this.notification = notification;
        this.attemptNumber = attemptNumber;
        this.type = type;
        this.status = status;
        this.errorMessage = errorMessage;
        this.createdAt = createdAt != null ? createdAt : LocalDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public NotificationEntity getNotification() {
        return notification;
    }

    public void setNotification(NotificationEntity notification) {
        this.notification = notification;
    }

    public int getAttemptNumber() {
        return attemptNumber;
    }

    public void setAttemptNumber(int attemptNumber) {
        this.attemptNumber = attemptNumber;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
