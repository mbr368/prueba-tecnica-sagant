package com.hub.notification;

import com.hub.notification.domain.*;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import com.hub.notification.infrastructure.persistence.NotificationEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@SpringBootTest
@ActiveProfiles("test")
public class CrashRecoveryIntegrationTest {

    @Autowired
    private JpaNotificationRepository jpaNotificationRepository;

    @Autowired
    private JpaDispatchAttemptRepository jpaDispatchAttemptRepository;

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    @BeforeEach
    public void setup() {
        int maxRetries = 5;
        for (int i = 0; i < maxRetries; i++) {
            try {
                jpaDispatchAttemptRepository.deleteAllInBatch();
                jpaNotificationRepository.deleteAllInBatch();
                break;
            } catch (Exception e) {
                if (i == maxRetries - 1) {
                    throw e;
                }
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    @Test
    public void testRecoveryOfOrphanedNotificationsOnReadyEvent() {
        // Insert orphaned RECEIVED notification directly to database bypassing dispatcher
        UUID orphanId1 = UUID.randomUUID();
        NotificationEntity orphan1 = new NotificationEntity(
                orphanId1,
                "OrphanLogger1",
                "Orphaned received",
                "This message was stuck in RECEIVED status",
                Priority.HIGH,
                Channel.LOG,
                Status.RECEIVED,
                Collections.emptyMap(),
                0,
                null,
                null,
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        jpaNotificationRepository.save(orphan1);

        // Insert orphaned PROCESSING notification directly to database bypassing dispatcher
        UUID orphanId2 = UUID.randomUUID();
        NotificationEntity orphan2 = new NotificationEntity(
                orphanId2,
                "OrphanLogger2",
                "Orphaned processing",
                "This message was stuck in PROCESSING status",
                Priority.LOW,
                Channel.LOG,
                Status.PROCESSING,
                Collections.emptyMap(),
                0,
                null,
                null,
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        jpaNotificationRepository.save(orphan2);

        // Ensure they are saved in the database in their orphaned states
        assertThat(jpaNotificationRepository.findById(orphanId1).get().getStatus()).isEqualTo(Status.RECEIVED);
        assertThat(jpaNotificationRepository.findById(orphanId2).get().getStatus()).isEqualTo(Status.PROCESSING);

        // Trigger the ApplicationReadyEvent manually to simulate server startup
        SpringApplication application = new SpringApplication();
        eventPublisher.publishEvent(new ApplicationReadyEvent(
                application,
                new String[]{},
                (ConfigurableApplicationContext) applicationContext,
                java.time.Duration.ofSeconds(1)
        ));

        // Use Awaitility to await asynchronous processing and dispatch
        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> {
            NotificationEntity entity1 = jpaNotificationRepository.findById(orphanId1).orElse(null);
            NotificationEntity entity2 = jpaNotificationRepository.findById(orphanId2).orElse(null);

            assertThat(entity1).isNotNull();
            assertThat(entity1.getStatus()).isEqualTo(Status.SENT);

            assertThat(entity2).isNotNull();
            assertThat(entity2.getStatus()).isEqualTo(Status.SENT);
        });

        // Verify dispatch attempts are registered
        assertThat(jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(orphanId1)).hasSize(1);
        assertThat(jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(orphanId2)).hasSize(1);
    }

    @Test
    public void testRecoveryWithCustomMaxRetries() {
        UUID orphanId = UUID.randomUUID();
        NotificationEntity orphan = new NotificationEntity(
                orphanId,
                "OrphanLoggerMaxRetries",
                "Orphaned max retries",
                "This message was stuck",
                Priority.HIGH,
                Channel.LOG,
                Status.RECEIVED,
                Collections.singletonMap("max_attempts", "5"),
                0,
                5,
                null,
                LocalDateTime.now(),
                LocalDateTime.now()
        );
        jpaNotificationRepository.save(orphan);

        SpringApplication application = new SpringApplication();
        eventPublisher.publishEvent(new ApplicationReadyEvent(
                application,
                new String[]{},
                (ConfigurableApplicationContext) applicationContext,
                java.time.Duration.ofSeconds(1)
        ));

        await().atMost(10, TimeUnit.SECONDS).untilAsserted(() -> {
            NotificationEntity entity = jpaNotificationRepository.findById(orphanId).orElse(null);
            assertThat(entity).isNotNull();
            assertThat(entity.getStatus()).isEqualTo(Status.SENT);
            assertThat(entity.getMaxRetries()).isEqualTo(5);
        });
    }
}
