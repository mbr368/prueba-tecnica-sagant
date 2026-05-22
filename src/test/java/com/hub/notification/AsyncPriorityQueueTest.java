package com.hub.notification;

import com.hub.notification.application.NotificationQueuePort;
import com.hub.notification.domain.*;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import com.hub.notification.infrastructure.sender.ChannelSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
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

    @Autowired
    @Qualifier("notificationTaskExecutor")
    private Executor executor;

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
        private CountDownLatch blockLatch = new CountDownLatch(1);
        private CountDownLatch coreLatch = new CountDownLatch(1); // 1 hilo core se bloqueará primero
        private volatile boolean shouldBlock = true;
        private final Semaphore sequentialSemaphore = new Semaphore(1);

        public void reset() {
            processedPriorities.clear();
            shouldBlock = true;
            blockLatch = new CountDownLatch(1);
            coreLatch = new CountDownLatch(1);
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
            } else {
                // Solo agregamos a la lista de prioridades procesadas los elementos de la cola del test.
                // Usamos un semáforo secuencial con retardo para asegurar que los hilos paralelos
                // registren su prioridad estrictamente en el orden exacto en que extrajeron las tareas de la cola.
                if (notification.getSubject() != null && notification.getSubject().startsWith("Queue item ")) {
                    try {
                        sequentialSemaphore.acquire();
                        processedPriorities.add(notification.getPriority());
                        Thread.sleep(100);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        sequentialSemaphore.release();
                    }
                }
            }
        }
    }

    @Test
    public void testPriorityQueueOrderingUnderSaturation() throws Exception {
        ThreadPoolTaskExecutor taskExecutor = (ThreadPoolTaskExecutor) executor;
        int originalCorePoolSize = taskExecutor.getCorePoolSize();
        int originalMaxPoolSize = taskExecutor.getMaxPoolSize();

        // Configuramos temporalmente el pool a un solo hilo activo para procesar secuencialmente
        // y evitar cualquier carrera de hilos en la etapa de persistencia y despacho del test.
        taskExecutor.setCorePoolSize(1);
        taskExecutor.setMaxPoolSize(1);

        try {
            // Encolamos 1 notificación inicial para llenar el único hilo activo del pool
            Notification notif = new Notification(
                    UUID.randomUUID(),
                    "recipient@test.com",
                    "Core thread filler 0",
                    "Body",
                    Priority.LOW,
                    Channel.EMAIL,
                    Status.RECEIVED,
                    null,
                    0,
                    null,
                    null,
                    null,
                    null
            );
            jpaNotificationRepository.save(new com.hub.notification.infrastructure.persistence.NotificationEntity(
                    notif.getId(), notif.getRecipient(), notif.getSubject(), notif.getBody(),
                    notif.getPriority(), notif.getChannel(), notif.getStatus(), notif.getMetadata(),
                    notif.getCurrentAttempts(), notif.getMaxRetries(), notif.getRetryDelay(), notif.getCreatedAt(), notif.getUpdatedAt()
            ));
            notificationQueuePort.enqueue(notif);

            // Esperar a que el único hilo del pool quede bloqueado en el sender
            boolean coreFilled = testChannelSender.getCoreLatch().await(30, TimeUnit.SECONDS);
            assertThat(coreFilled).isTrue();

            // Ahora que el pool está lleno y bloqueado, enviamos notificaciones de distintas prioridades
            // que quedarán retenidas en la PriorityBlockingQueue.
            // Insertamos alternadamente para validar que el ordenamiento de la cola funcione independientemente del orden de inserción.
            List<Notification> queueItems = new ArrayList<>();
            Priority[] prioritiesToTest = {
                    Priority.LOW, Priority.HIGH, Priority.MEDIUM, Priority.LOW, Priority.HIGH, 
                    Priority.MEDIUM, Priority.LOW, Priority.HIGH, Priority.MEDIUM
            };

            for (int i = 0; i < prioritiesToTest.length; i++) {
                Notification queueNotif = new Notification(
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
                        null,
                        null,
                        null
                );
                jpaNotificationRepository.save(new com.hub.notification.infrastructure.persistence.NotificationEntity(
                        queueNotif.getId(), queueNotif.getRecipient(), queueNotif.getSubject(), queueNotif.getBody(),
                        queueNotif.getPriority(), queueNotif.getChannel(), queueNotif.getStatus(), queueNotif.getMetadata(),
                        queueNotif.getCurrentAttempts(), queueNotif.getMaxRetries(), queueNotif.getRetryDelay(), queueNotif.getCreatedAt(), queueNotif.getUpdatedAt()
                ));
                queueItems.add(queueNotif);
            }

            // Encolamos las de la cola
            for (Notification queueNotif : queueItems) {
                notificationQueuePort.enqueue(queueNotif);
            }

            // Desbloqueamos el sender para que comience a procesar el remanente de la cola secuencialmente
            testChannelSender.unblock();

            // Esperamos un tiempo prudente a que terminen de procesarse todos los mensajes encolados
            Thread.sleep(2000);

            List<Priority> queuedProcessed = testChannelSender.getProcessedPriorities();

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
        } finally {
            // Restablecemos la configuración original del pool para no afectar a otros componentes
            // Establecemos primero maxPoolSize para evitar la validación de corePoolSize <= maxPoolSize
            taskExecutor.setMaxPoolSize(originalMaxPoolSize);
            taskExecutor.setCorePoolSize(originalCorePoolSize);
        }
    }
}
