package com.hub.notification.application;

import com.hub.notification.domain.*;
import com.hub.notification.infrastructure.monitoring.MetricsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DataIntegrityViolationException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class IngressNotificationUseCaseTest {

    private NotificationRepository notificationRepository;
    private TransactionalIngressService transactionalIngressService;
    private NotificationQueuePort notificationQueuePort;
    private MetricsService metricsService;
    private IngressNotificationUseCase ingressNotificationUseCase;

    @BeforeEach
    void setUp() {
        notificationRepository = Mockito.mock(NotificationRepository.class);
        transactionalIngressService = new TransactionalIngressService(notificationRepository);
        notificationQueuePort = Mockito.mock(NotificationQueuePort.class);
        metricsService = new MetricsService(new SimpleMeterRegistry());
        ingressNotificationUseCase = new IngressNotificationUseCase(
                notificationRepository,
                transactionalIngressService,
                notificationQueuePort,
                metricsService
        );
    }

    @Test
    void testIngressWithoutIdempotencyKey() {
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        UUID expectedId = notification.getId();

        UUID result = ingressNotificationUseCase.ingress(notification, null);

        assertThat(result).isEqualTo(expectedId);
        verify(notificationRepository).save(notification);
        verify(notificationQueuePort).enqueue(notification);
    }

    @Test
    void testIngressWithIdempotencyKeyExisting() {
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        String idempotencyKey = "key123";
        UUID existingId = UUID.randomUUID();

        when(notificationRepository.findNotificationIdByIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existingId));

        UUID result = ingressNotificationUseCase.ingress(notification, idempotencyKey);

        assertThat(result).isEqualTo(existingId);
        verify(notificationRepository, never()).save(any());
        verify(notificationQueuePort, never()).enqueue(any());
    }

    @Test
    void testIngressWithIdempotencyKeyNew() {
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        String idempotencyKey = "key123";
        UUID expectedId = notification.getId();

        when(notificationRepository.findNotificationIdByIdempotencyKey(idempotencyKey)).thenReturn(Optional.empty());

        UUID result = ingressNotificationUseCase.ingress(notification, idempotencyKey);

        assertThat(result).isEqualTo(expectedId);
        verify(notificationRepository).save(notification);
        verify(notificationRepository).saveIdempotency(idempotencyKey, expectedId);
        verify(notificationQueuePort).enqueue(notification);
    }

    @Test
    void testIngressWithIdempotencyKeyConcurrencyCollision() {
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        String idempotencyKey = "key123";
        UUID winningId = UUID.randomUUID();

        when(notificationRepository.findNotificationIdByIdempotencyKey(idempotencyKey))
                .thenReturn(Optional.empty()) // First check empty
                .thenReturn(Optional.of(winningId)); // Second check after collision returns winner

        doThrow(new DataIntegrityViolationException("Collision")).when(notificationRepository).saveIdempotency(idempotencyKey, notification.getId());

        UUID result = ingressNotificationUseCase.ingress(notification, idempotencyKey);

        assertThat(result).isEqualTo(winningId);
        verify(notificationQueuePort, never()).enqueue(any()); // Discarded due to collision
    }
    
    @Test
    void testIngressWithIdempotencyKeyConcurrencyCollisionNotFound() {
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        String idempotencyKey = "key123";

        when(notificationRepository.findNotificationIdByIdempotencyKey(idempotencyKey))
                .thenReturn(Optional.empty()) // First check empty
                .thenReturn(Optional.empty()); // Second check still empty

        doThrow(new DataIntegrityViolationException("Collision")).when(notificationRepository).saveIdempotency(idempotencyKey, notification.getId());

        assertThrows(IllegalStateException.class, () -> ingressNotificationUseCase.ingress(notification, idempotencyKey));
    }
    
    @Test
    void testAuditReceivedIfLogChannel() {
        Notification notification = new Notification("logger", "Subject", "Body", Priority.MEDIUM, Channel.LOG, null);
        UUID expectedId = notification.getId();

        UUID result = ingressNotificationUseCase.ingress(notification, null);

        assertThat(result).isEqualTo(expectedId);
        verify(notificationQueuePort).enqueue(notification);
        // LogSenderAdapter.auditReceived is a static method, difficult to verify here, but we hit the branch.
    }

    @Test
    void testIngressWithBlankIdempotencyKey() {
        Notification notification = new Notification("test@example.com", "Subject", "Body", Priority.MEDIUM, Channel.EMAIL, null);
        UUID expectedId = notification.getId();

        UUID result = ingressNotificationUseCase.ingress(notification, "   "); // blank key

        assertThat(result).isEqualTo(expectedId);
        verify(notificationRepository).save(notification);
        // Should not call saveIdempotency
        verify(notificationRepository, never()).saveIdempotency(any(), any());
        verify(notificationQueuePort).enqueue(notification);
    }
}
