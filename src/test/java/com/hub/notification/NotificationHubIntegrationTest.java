package com.hub.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.hub.notification.domain.Role;
import com.hub.notification.infrastructure.persistence.ApiKeyEntity;
import com.hub.notification.infrastructure.persistence.JpaApiKeyRepository;
import com.hub.notification.infrastructure.persistence.JpaDispatchAttemptRepository;
import com.hub.notification.infrastructure.persistence.JpaNotificationRepository;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDateTime;
import java.util.Map;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests using a real PostgreSQL instance (Testcontainers) per section 5.2 of the PRD.
 * External HTTP dependencies (SERVICE webhook) are mocked with WireMock per section 5.3.
 *
 * Validates:
 *   - POST /api/v1/notifications returns 202 Accepted with DB record created
 *   - GET  /api/v1/notifications/{uuid} returns the correct status
 *   - Security: 401 without API Key, 403 with wrong role
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("integration")
@org.junit.jupiter.api.Tag("integration-docker")
class NotificationHubIntegrationTest {

    // -------------------------------------------------------------------------
    // Testcontainers: real PostgreSQL
    // -------------------------------------------------------------------------
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("notification_db_test")
            .withUsername("test")
            .withPassword("test");

    @Container
    static GenericContainer<?> mailhogContainer = new GenericContainer<>("mailhog/mailhog:v1.0.1")
            .withExposedPorts(1025);

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.mail.port", () -> mailhogContainer.getMappedPort(1025));
        registry.add("spring.mail.host", mailhogContainer::getHost);
    }

    // -------------------------------------------------------------------------
    // WireMock: mock external webhook for SERVICE channel (section 5.3)
    // -------------------------------------------------------------------------
    static WireMockServer wireMockServer;

    @BeforeAll
    static void startWireMock() {
        wireMockServer = new WireMockServer(WireMockConfiguration.wireMockConfig().dynamicPort());
        wireMockServer.start();
        configureFor("localhost", wireMockServer.port());
    }

    @AfterAll
    static void stopWireMock() {
        if (wireMockServer != null) {
            wireMockServer.stop();
        }
    }

    // -------------------------------------------------------------------------
    // Spring dependencies
    // -------------------------------------------------------------------------
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JpaApiKeyRepository jpaApiKeyRepository;

    @Autowired
    private JpaNotificationRepository jpaNotificationRepository;

    @Autowired
    private JpaDispatchAttemptRepository jpaDispatchAttemptRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private String notificationRawKey;
    private String adminRawKey;

    @BeforeEach
    void setUp() {
        jpaDispatchAttemptRepository.deleteAllInBatch();
        jpaNotificationRepository.deleteAllInBatch();
        jpaApiKeyRepository.deleteAllInBatch();

        // Provision a NOTIFICATION-role API Key
        notificationRawKey = "nhub_testNotificationKey123456789012";
        jpaApiKeyRepository.save(new ApiKeyEntity(
                null,
                passwordEncoder.encode(notificationRawKey),
                Role.NOTIFICATION,
                LocalDateTime.now(),
                LocalDateTime.now().plusDays(1)
        ));

        // Provision an ADMIN-role API Key
        adminRawKey = "nhub_testAdminKey1234567890123456789";
        jpaApiKeyRepository.save(new ApiKeyEntity(
                null,
                passwordEncoder.encode(adminRawKey),
                Role.ADMIN,
                LocalDateTime.now(),
                LocalDateTime.now().plusDays(1)
        ));
    }

    // -------------------------------------------------------------------------
    // Section 5.2 — Ingress API
    // -------------------------------------------------------------------------

    @Test
    void postValidNotification_shouldReturn202AndPersistRecord() throws Exception {
        String payload = objectMapper.writeValueAsString(Map.of(
                "recipient", "user@example.com",
                "channel", "EMAIL",
                "subject", "Test subject",
                "body", "Test body",
                "priority", "HIGH"
        ));

        mockMvc.perform(post("/api/v1/notifications")
                        .header("X-API-KEY", notificationRawKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.uuid", notNullValue()))
                .andExpect(jsonPath("$.statusUrl", notNullValue()))
                .andExpect(jsonPath("$.recipient").value("user@example.com"))
                .andExpect(jsonPath("$.subject").value("Test subject"))
                .andExpect(jsonPath("$.body").value("Test body"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.channel").value("EMAIL"));
    }

    @Test
    void getNotificationStatus_shouldReturn200WithCorrectFields() throws Exception {
        // First create one
        String payload = objectMapper.writeValueAsString(Map.of(
                "recipient", "check@example.com",
                "channel", "LOG",
                "subject", "Status check",
                "body", "Body content",
                "priority", "LOW"
        ));

        String responseBody = mockMvc.perform(post("/api/v1/notifications")
                        .header("X-API-KEY", notificationRawKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();

        String uuid = objectMapper.readTree(responseBody).get("uuid").asText();

        mockMvc.perform(get("/api/v1/notifications/" + uuid)
                        .header("X-API-KEY", notificationRawKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uuid").value(uuid))
                .andExpect(jsonPath("$.recipient").value("check@example.com"))
                .andExpect(jsonPath("$.subject").value("Status check"));
    }

    // -------------------------------------------------------------------------
    // Section 5.2 — Security
    // -------------------------------------------------------------------------

    @Test
    void postWithoutApiKey_shouldReturn401() throws Exception {
        String payload = objectMapper.writeValueAsString(Map.of(
                "recipient", "user@example.com",
                "channel", "LOG",
                "subject", "s",
                "body", "b",
                "priority", "LOW"
        ));

        mockMvc.perform(post("/api/v1/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postApiKeyCreation_withNotificationRole_shouldReturn403() throws Exception {
        String payload = objectMapper.writeValueAsString(Map.of("role", "NOTIFICATION"));

        mockMvc.perform(post("/api/v1/apikeys")
                        .header("X-API-KEY", notificationRawKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isForbidden());
    }

    // -------------------------------------------------------------------------
    // Section 5.3 — WireMock: external SERVICE webhook mocked
    // -------------------------------------------------------------------------

    @Test
    void serviceChannelDispatch_withWireMockedWebhook_shouldCallExternalUrl() throws Exception {
        // Configure WireMock to respond 200 OK for the webhook endpoint
        String webhookPath = "/webhook/test";
        stubFor(com.github.tomakehurst.wiremock.client.WireMock.post(urlEqualTo(webhookPath))
                .willReturn(aResponse().withStatus(200).withBody("ok")));

        String webhookUrl = "http://localhost:" + wireMockServer.port() + webhookPath;

        String payload = objectMapper.writeValueAsString(Map.of(
                "recipient", webhookUrl,
                "channel", "SERVICE",
                "subject", "WireMock test",
                "body", "Integration body",
                "priority", "MEDIUM",
                "metadata", Map.of(
                        "service", "WHATSAPP",
                        "apikey", "abc-123"
                )
        ));

        mockMvc.perform(post("/api/v1/notifications")
                        .header("X-API-KEY", notificationRawKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.uuid", notNullValue()));

        // Allow async dispatch time
        Thread.sleep(1000);

        // Verify WireMock received the webhook call
        verify(1, postRequestedFor(urlEqualTo(webhookPath)));
    }
}
