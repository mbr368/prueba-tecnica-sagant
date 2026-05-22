package com.hub.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hub.notification.domain.Channel;
import com.hub.notification.domain.Priority;
import com.hub.notification.domain.Role;
import com.hub.notification.infrastructure.persistence.ApiKeyEntity;
import com.hub.notification.infrastructure.persistence.JpaApiKeyRepository;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.persistence.JpaIdempotencyRepository;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import com.hub.notification.infrastructure.web.dto.NotificationRequest;
import com.hub.notification.infrastructure.web.dto.NotificationResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;

import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IngressIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JpaApiKeyRepository jpaApiKeyRepository;

    @Autowired
    private JpaNotificationRepository jpaNotificationRepository;

    @Autowired
    private JpaDispatchAttemptRepository jpaDispatchAttemptRepository;

    @Autowired
    private JpaIdempotencyRepository jpaIdempotencyRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String NOTIFICATION_RAW_KEY = "nhub_NOTIFICATION_TOKEN_FOR_INGRESS_TESTS";

    @BeforeEach
    void setUp() {
        int maxRetries = 5;
        for (int i = 0; i < maxRetries; i++) {
            try {
                jpaIdempotencyRepository.deleteAllInBatch();
                jpaDispatchAttemptRepository.deleteAllInBatch();
                jpaNotificationRepository.deleteAllInBatch();
                jpaApiKeyRepository.deleteAllInBatch();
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

        // Registrar una API Key activa válida con rol NOTIFICATION para las pruebas
        ApiKeyEntity keyEntity = new ApiKeyEntity(
                null,
                passwordEncoder.encode(NOTIFICATION_RAW_KEY),
                Role.NOTIFICATION,
                LocalDateTime.now(),
                LocalDateTime.now().plusDays(10)
        );
        jpaApiKeyRepository.save(keyEntity);
    }

    @Test
    void whenIngestValidLogNotification_shouldReturn202AcceptedWithHateoas() throws Exception {
        NotificationRequest request = new NotificationRequest(
                "SystemAuditLogger",
                "Disk space warning",
                "Disk /dev/sda1 utilization is at 92%",
                Priority.MEDIUM,
                Channel.LOG,
                Collections.emptyMap()
        );

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.recipient").value("SystemAuditLogger"))
                .andExpect(jsonPath("$.priority").value("MEDIUM"))
                .andExpect(jsonPath("$.channel").value("LOG"))
                .andExpect(jsonPath("$.status").value("RECEIVED"))
                .andExpect(jsonPath("$.statusUrl", containsString("/api/v1/notifications/")))
                .andExpect(jsonPath("$.createdAt").exists());
    }

    @Test
    void whenIngestValidEmailNotification_shouldReturn202Accepted() throws Exception {
        NotificationRequest request = new NotificationRequest(
                "john.doe@example.com",
                "Action Required",
                "Please verify your email address",
                Priority.HIGH,
                Channel.EMAIL,
                Collections.emptyMap()
        );

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());
    }

    @Test
    void whenIngestValidServiceNotification_shouldReturn202Accepted() throws Exception {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("service", "TELEGRAM");
        metadata.put("apikey", "botTokenSecret123");
        metadata.put("url", "https://api.telegram.org/bot123/sendMessage");

        NotificationRequest request = new NotificationRequest(
                "https://api.telegram.org/bot123/sendMessage",
                "System Alert",
                "CPU usage exceeded 95%",
                Priority.HIGH,
                Channel.SERVICE,
                metadata
        );

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted());
    }

    @Test
    void whenIngestInvalidEmailFormat_shouldReturn400BadRequestNivel2() throws Exception {
        NotificationRequest request = new NotificationRequest(
                "invalid_email_format",
                "Subject",
                "Body content",
                Priority.MEDIUM,
                Channel.EMAIL,
                Collections.emptyMap()
        );

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Violación de reglas de negocio (Nivel 2)"))
                .andExpect(jsonPath("$.detail", containsString("Recipient must be a valid email address")));
    }

    @Test
    void whenIngestServiceNotificationMissingMetadata_shouldReturn400BadRequestNivel2() throws Exception {
        NotificationRequest request = new NotificationRequest(
                "https://api.telegram.org/bot123",
                "Subject",
                "Body content",
                Priority.MEDIUM,
                Channel.SERVICE,
                Collections.emptyMap()
        );

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Violación de reglas de negocio (Nivel 2)"))
                .andExpect(jsonPath("$.detail", containsString("Metadata is mandatory for SERVICE channel")));
    }

    @Test
    void whenIngestServiceNotificationInvalidServiceMetadata_shouldReturn400BadRequestNivel2() throws Exception {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("service", "SLACK"); // Solo admite TELEGRAM o WHATSAPP en mayúsculas
        metadata.put("apikey", "xyz");
        metadata.put("url", "https://api.telegram.org");

        NotificationRequest request = new NotificationRequest(
                "https://api.telegram.org",
                "Subject",
                "Body",
                Priority.LOW,
                Channel.SERVICE,
                metadata
        );

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("Metadata 'service' must be strictly 'WHATSAPP' or 'TELEGRAM'")));
    }

    @Test
    void whenIngestNotificationWithInvalidMaxAttempts_shouldReturn400BadRequestNivel2() throws Exception {
        Map<String, String> metadata = new HashMap<>();
        metadata.put("max_attempts", "15"); // Límite máximo es 10

        NotificationRequest request = new NotificationRequest(
                "john@example.com",
                "Subject",
                "Body",
                Priority.LOW,
                Channel.EMAIL,
                metadata
        );

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("Metadata 'max_attempts' must be between 0 and 10")));
    }

    @Test
    void whenIngestNotificationWithInvalidJakartaPriority_shouldReturn400BadRequestNivel1() throws Exception {
        // Enviar body de JSON con prioridad nula para violar validación Nivel 1 (Jakarta)
        String jsonPayload = """
                {
                    "recipient": "user@example.com",
                    "subject": "Hello",
                    "body": "Welcome",
                    "priority": null,
                    "channel": "EMAIL"
                }
                """;

        mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(jsonPayload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Validación fallida (Nivel 1)"))
                .andExpect(jsonPath("$.invalid_fields", containsString("Priority is mandatory")));
    }

    @Test
    void whenGetExistingNotificationStatus_shouldReturn200Ok() throws Exception {
        NotificationRequest request = new NotificationRequest(
                "user@example.com",
                "Title",
                "Body",
                Priority.LOW,
                Channel.EMAIL,
                Collections.emptyMap()
        );

        MvcResult result = mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andReturn();

        NotificationResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(),
                NotificationResponse.class
        );

        mockMvc.perform(get("/api/v1/notifications/" + response.id())
                .header("X-API-KEY", NOTIFICATION_RAW_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(response.id().toString()))
                .andExpect(jsonPath("$.recipient").value("user@example.com"))
                .andExpect(jsonPath("$.status", org.hamcrest.Matchers.anyOf(
                        org.hamcrest.Matchers.is("RECEIVED"),
                        org.hamcrest.Matchers.is("PROCESSING"),
                        org.hamcrest.Matchers.is("SENT"),
                        org.hamcrest.Matchers.is("FAILED")
                )));
    }

    @Test
    void whenGetNonExistingNotificationStatus_shouldReturn404NotFound() throws Exception {
        UUID randomId = UUID.randomUUID();

        mockMvc.perform(get("/api/v1/notifications/" + randomId)
                .header("X-API-KEY", NOTIFICATION_RAW_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Recurso no encontrado"));
    }

    @Test
    void whenPostMultipleTimesWithSameIdempotencyKeySequentially_shouldReturnSameResponse() throws Exception {
        NotificationRequest request = new NotificationRequest(
                "user@example.com",
                "Subject",
                "Body",
                Priority.LOW,
                Channel.EMAIL,
                Collections.emptyMap()
        );

        String idempotencyKey = "idemp_key_sequential_test_" + UUID.randomUUID();

        // Primera petición: crea la notificación
        MvcResult result1 = mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andReturn();

        NotificationResponse response1 = objectMapper.readValue(
                result1.getResponse().getContentAsString(),
                NotificationResponse.class
        );

        // Segunda petición idéntica: debe recuperar la preexistente y retornar exactamente el mismo UUID
        MvcResult result2 = mockMvc.perform(post("/api/v1/notifications")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andReturn();

        NotificationResponse response2 = objectMapper.readValue(
                result2.getResponse().getContentAsString(),
                NotificationResponse.class
        );

        assertEquals(response1.id(), response2.id(), "Ambas peticiones secuenciales deben retornar el mismo UUID");
        assertEquals(1, jpaNotificationRepository.count(), "La base de datos debe contener exactamente 1 notificación física");
        assertEquals(1, jpaIdempotencyRepository.count(), "La base de datos debe contener exactamente 1 llave de idempotencia registrada");
    }

    @Test
    void whenConcurrentRequestsWithSameIdempotencyKeyCollides_shouldPreventDuplicatesAndReturnSameResponse() throws Exception {
        NotificationRequest request = new NotificationRequest(
                "user.concurrent@example.com",
                "Concurrent Alert",
                "System stress test",
                Priority.HIGH,
                Channel.EMAIL,
                Collections.emptyMap()
        );

        String idempotencyKey = "idemp_key_concurrent_test_" + UUID.randomUUID();
        int totalThreads = 20;

        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(totalThreads);

        List<Future<MvcResult>> futures = new ArrayList<>();

        for (int i = 0; i < totalThreads; i++) {
            futures.add(executor.submit(() -> {
                startLatch.await(); // Esperar la señal de arranque coordinado
                try {
                    return mockMvc.perform(post("/api/v1/notifications")
                            .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                            .header("Idempotency-Key", idempotencyKey)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(request)))
                            .andReturn();
                } finally {
                    finishLatch.countDown();
                }
            }));
        }

        // Señal de inicio simultáneo de todos los hilos concurrentes
        startLatch.countDown();
        finishLatch.await(); // Esperar a que terminen todos

        executor.shutdown();

        // Validar resultados de todas las peticiones concurrentes
        Set<UUID> returnedIds = new HashSet<>();
        for (Future<MvcResult> future : futures) {
            MvcResult result = future.get();
            assertEquals(202, result.getResponse().getStatus(), "Cada hilo concurrente debe recibir 202 Accepted");

            NotificationResponse response = objectMapper.readValue(
                    result.getResponse().getContentAsString(),
                    NotificationResponse.class
            );
            assertNotNull(response.id());
            returnedIds.add(response.id());
        }

        // Criterio de Aceptación Crucial:
        // 1. Todos los hilos deben haber retornado exactamente el mismo UUID.
        assertEquals(1, returnedIds.size(), "Todos los hilos concurrentes deben acordar exactamente el mismo UUID");

        // 2. Solo debe haber 1 registro en la tabla NOTIFICATIONS física (evitando cualquier duplicación).
        assertEquals(1, jpaNotificationRepository.count(), "La base de datos debe contener únicamente 1 notificación guardada físicamente");

        // 3. Solo debe haber 1 llave de idempotencia registrada.
        assertEquals(1, jpaIdempotencyRepository.count(), "La base de datos debe contener únicamente 1 llave de idempotencia");
    }
}
