package com.hub.notification;

import com.hub.notification.application.IngressNotificationUseCase;
import com.hub.notification.domain.*;
import com.hub.notification.infrastructure.persistence.DispatchAttemptEntity;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import com.hub.notification.infrastructure.persistence.NotificationEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.Collections;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public class SendersIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private IngressNotificationUseCase ingressNotificationUseCase;

    @Autowired
    private JpaNotificationRepository jpaNotificationRepository;

    @Autowired
    private JpaDispatchAttemptRepository jpaDispatchAttemptRepository;

    @MockBean
    private JavaMailSender javaMailSender;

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
        doNothing().when(javaMailSender).send(any(org.springframework.mail.SimpleMailMessage.class));
    }

    @Test
    public void testLogSenderWritesToIsolatedAuditFile() throws Exception {
        Notification notif = new Notification(
                UUID.randomUUID(),
                "SystemAudit",
                "Log Subject",
                "This is a log notification payload test message body",
                Priority.LOW,
                Channel.LOG,
                Status.RECEIVED,
                Collections.emptyMap(),
                0,
                null,
                null,
                null,
                null
        );

        ingressNotificationUseCase.ingress(notif, null);

        // Esperar un poco a que se ejecute el despacho asíncrono
        Thread.sleep(1000);

        // Validar que se haya guardado y marcado como SENT
        NotificationEntity entity = jpaNotificationRepository.findById(notif.getId()).orElse(null);
        assertThat(entity).isNotNull();
        assertThat(entity.getStatus()).isEqualTo(Status.SENT);

        // Validar que el intento quede registrado en la base de datos como SENT
        List<DispatchAttemptEntity> attempts = jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(notif.getId());
        assertThat(attempts).hasSize(1);
        assertThat(attempts.get(0).getStatus()).isEqualTo("SENT");

        // Validar que el archivo físico exista en logs/notification-audit.log
        File logFile = new File("logs/notification-audit.log");
        assertThat(logFile.exists()).isTrue();
        assertThat(logFile.length()).isGreaterThan(0);
    }

    @Test
    public void testEmailSenderSimulatesFailureAndRetries() throws Exception {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("status", "FAIL");
        metadata.put("max_attempts", "2");
        metadata.put("retry_delay", "1"); // 1 segundo de retraso para que corra rápido en el test

        Notification notif = new Notification(
                UUID.randomUUID(),
                "errorRecipient@test.com",
                "SMTP Fail Subject",
                "This should trigger SMTP error",
                Priority.HIGH,
                Channel.EMAIL,
                Status.RECEIVED,
                metadata,
                0,
                null,
                null,
                null,
                null
        );

        ingressNotificationUseCase.ingress(notif, null);

        // Esperamos a que corra el primer intento y el reintento (delay de 1s + margen de procesamiento)
        Thread.sleep(2500);

        NotificationEntity entity = jpaNotificationRepository.findById(notif.getId()).orElse(null);
        assertThat(entity).isNotNull();
        // Al fallar ambos intentos (max_attempts = 2), debe terminar en FAILED
        assertThat(entity.getStatus()).isEqualTo(Status.FAILED);
        assertThat(entity.getCurrentAttempts()).isEqualTo(2);

        // Validar que se hayan registrado 2 intentos en DISPATCHES en estado FAIL
        List<DispatchAttemptEntity> attempts = jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(notif.getId());
        assertThat(attempts).hasSize(2);
        assertThat(attempts.get(0).getStatus()).isEqualTo("FAIL");
        assertThat(attempts.get(0).getErrorMessage()).contains("Simulated SMTP connection failure");
        assertThat(attempts.get(1).getStatus()).isEqualTo("FAIL");
    }

    @Test
    public void testServiceSenderCallsWebhookSuccessfully() throws Exception {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("service", "WHATSAPP");
        metadata.put("apikey", "test-api-key");
        metadata.put("url", "http://localhost:" + port + "/api/v1/webhook");

        Notification notif = new Notification(
                UUID.randomUUID(),
                "http://localhost:" + port + "/api/v1/webhook",
                "Webhook Subject",
                "Webhook Body",
                Priority.MEDIUM,
                Channel.SERVICE,
                Status.RECEIVED,
                metadata,
                0,
                null,
                null,
                null,
                null
        );

        ingressNotificationUseCase.ingress(notif, null);

        Thread.sleep(1000);

        NotificationEntity entity = jpaNotificationRepository.findById(notif.getId()).orElse(null);
        assertThat(entity).isNotNull();
        assertThat(entity.getStatus()).isEqualTo(Status.SENT);

        List<DispatchAttemptEntity> attempts = jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(notif.getId());
        assertThat(attempts).hasSize(1);
        assertThat(attempts.get(0).getStatus()).isEqualTo("SENT");
    }

    @Test
    public void testServiceSenderWebhookFailsAndRetries() throws Exception {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("service", "TELEGRAM");
        metadata.put("apikey", "test-api-key");
        metadata.put("url", "http://localhost:" + port + "/api/v1/webhook");
        metadata.put("status", "FAIL"); // Simulador de falla 500 en el webhook
        metadata.put("max_attempts", "2");
        metadata.put("retry_delay", "1");

        Notification notif = new Notification(
                UUID.randomUUID(),
                "http://localhost:" + port + "/api/v1/webhook",
                "Webhook Failure Subject",
                "Webhook Failure Body",
                Priority.HIGH,
                Channel.SERVICE,
                Status.RECEIVED,
                metadata,
                0,
                null,
                null,
                null,
                null
        );

        ingressNotificationUseCase.ingress(notif, null);

        Thread.sleep(2500);

        NotificationEntity entity = jpaNotificationRepository.findById(notif.getId()).orElse(null);
        assertThat(entity).isNotNull();
        assertThat(entity.getStatus()).isEqualTo(Status.FAILED);
        assertThat(entity.getCurrentAttempts()).isEqualTo(2);

        List<DispatchAttemptEntity> attempts = jpaDispatchAttemptRepository.findByNotificationIdOrderByAttemptNumberAsc(notif.getId());
        assertThat(attempts).hasSize(2);
        assertThat(attempts.get(0).getStatus()).isEqualTo("FAIL");
        assertThat(attempts.get(1).getStatus()).isEqualTo("FAIL");
    }
}
