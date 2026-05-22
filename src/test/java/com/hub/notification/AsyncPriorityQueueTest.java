package com.hub.notification;

import com.hub.notification.application.NotificationQueuePort;
import com.hub.notification.domain.*;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import com.hub.notification.infrastructure.sender.ChannelSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
public class AsyncPriorityQueueTest {

    @Autowired
    private NotificationQueuePort notificationQueuePort;

    @Autowired
    private JpaNotificationRepository jpaNotificationRepository;

    @Autowired
    private JpaDispatchAttemptRepository jpaDispatchAttemptRepository;

    @Autowired
    private TestChannelSender testChannelSender;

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
        testChannelSender.reset();
    }

    @TestConfiguration
    public static class TestConfig {
        @Bean
        @Primary
        @org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
        public TestChannelSender testChannelSender() {
            return new TestChannelSender();
        }
    }

    @org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
    public static class TestChannelSender implements ChannelSender {
        private final List<Priority> processedPriorities = new CopyOnWriteArrayList<>();
        private final CountDownLatch blockLatch = new CountDownLatch(1);
        private final CountDownLatch coreLatch = new CountDownLatch(10); // 10 hilos core se bloquearán primero
        private volatile boolean shouldBlock = true;

        public void reset() {
            processedPriorities.clear();
            shouldBlock = true;
        }

        public void unblock() {
            shouldBlock = false;
            blockLatch.countDown();
        }

        public List<Priority> getProcessedPriorities() {
            return processedPriorities;
        }

        public CountDownLatch getCoreLatch() {
            return coreLatch;
        }

        @Override
        public boolean supports(Channel channel) {
            return true; // Capturamos todos los canales en esta prueba
        }

        @Override
        public void send(Notification notification) {
            if (shouldBlock) {
                coreLatch.countDown();
                try {
                    // Espera a que liberemos el bloqueo para que se acumulen en la cola
                    blockLatch.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            // Agrega a la lista de prioridades procesadas
            processedPriorities.add(notification.getPriority());
        }
    }

    @Test
    public void testPriorityQueueOrderingUnderSaturation() throws Exception {
        // Encolamos 10 notificaciones iniciales para llenar los 10 hilos activos del core pool
        for (int i = 0; i < 10; i++) {
            Notification notif = new Notification(
                    UUID.randomUUID(),
                    "recipient@test.com",
                    "Core thread filler " + i,
                    "Body",
                    Priority.LOW,
                    Channel.EMAIL,
                    Status.RECEIVED,
                    null,
                    0,
                    null,
                    null
            );
            jpaNotificationRepository.save(new com.hub.notification.infrastructure.persistence.NotificationEntity(
                    notif.getId(), notif.getRecipient(), notif.getSubject(), notif.getBody(),
                    notif.getPriority(), notif.getChannel(), notif.getStatus(), notif.getMetadata(),
                    notif.getCurrentAttempts(), notif.getCreatedAt(), notif.getUpdatedAt()
            ));
            notificationQueuePort.enqueue(notif);
        }

        // Esperar a que los 10 hilos del core pool queden bloqueados en el sender
        boolean coreFilled = testChannelSender.getCoreLatch().await(30, TimeUnit.SECONDS);
        assertThat(coreFilled).isTrue();

        // Ahora que el core pool está lleno y bloqueado, enviamos notificaciones de distintas prioridades
        // que quedarán retenidas en la PriorityBlockingQueue.
        // Insertamos alternadamente para validar que el ordenamiento de la cola funcione independientemente del orden de inserción.
        List<Notification> queueItems = new ArrayList<>();
        Priority[] prioritiesToTest = {
                Priority.LOW, Priority.HIGH, Priority.MEDIUM, Priority.LOW, Priority.HIGH, 
                Priority.MEDIUM, Priority.LOW, Priority.HIGH, Priority.MEDIUM
        };

        for (int i = 0; i < prioritiesToTest.length; i++) {
            Notification notif = new Notification(
                    UUID.randomUUID(),
                    "recipient@test.com",
                    "Queue item " + i,
                    "Body",
                    prioritiesToTest[i],
                    Channel.EMAIL,
                    Status.RECEIVED,
                    null,
                    0,
                    null,
                    null
            );
            jpaNotificationRepository.save(new com.hub.notification.infrastructure.persistence.NotificationEntity(
                    notif.getId(), notif.getRecipient(), notif.getSubject(), notif.getBody(),
                    notif.getPriority(), notif.getChannel(), notif.getStatus(), notif.getMetadata(),
                    notif.getCurrentAttempts(), notif.getCreatedAt(), notif.getUpdatedAt()
            ));
            queueItems.add(notif);
        }

        // Encolamos las de la cola
        for (Notification notif : queueItems) {
            notificationQueuePort.enqueue(notif);
        }

        // Desbloqueamos el sender para que comience a procesar el remanente de la cola
        testChannelSender.unblock();

        // Esperamos un tiempo prudente a que terminen de procesarse todos los mensajes encolados
        Thread.sleep(2000);

        List<Priority> processed = testChannelSender.getProcessedPriorities();
        // Los primeros 10 elementos corresponden a los llenadores del core pool (LOW)
        // Los siguientes 9 elementos deben procesarse estrictamente ordenados de mayor a menor prioridad:
        // HIGH, HIGH, HIGH, MEDIUM, MEDIUM, MEDIUM, LOW, LOW, LOW
        List<Priority> queuedProcessed = processed.subList(10, processed.size());

        assertThat(queuedProcessed).hasSize(9);
        
        // Verificamos que las primeras 3 de la cola sean HIGH
        assertThat(queuedProcessed.get(0)).isEqualTo(Priority.HIGH);
        assertThat(queuedProcessed.get(1)).isEqualTo(Priority.HIGH);
        assertThat(queuedProcessed.get(2)).isEqualTo(Priority.HIGH);

        // Las siguientes 3 sean MEDIUM
        assertThat(queuedProcessed.get(3)).isEqualTo(Priority.MEDIUM);
        assertThat(queuedProcessed.get(4)).isEqualTo(Priority.MEDIUM);
        assertThat(queuedProcessed.get(5)).isEqualTo(Priority.MEDIUM);

        // Las últimas 3 sean LOW
        assertThat(queuedProcessed.get(6)).isEqualTo(Priority.LOW);
        assertThat(queuedProcessed.get(7)).isEqualTo(Priority.LOW);
        assertThat(queuedProcessed.get(8)).isEqualTo(Priority.LOW);
    }
}
