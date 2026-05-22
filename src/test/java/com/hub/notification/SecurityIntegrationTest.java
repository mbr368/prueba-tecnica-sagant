package com.hub.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hub.notification.domain.Role;
import com.hub.notification.infrastructure.persistence.ApiKeyEntity;
import com.hub.notification.infrastructure.persistence.JpaApiKeyRepository;
import com.hub.notification.infrastructure.web.dto.ApiKeyRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JpaApiKeyRepository jpaApiKeyRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ObjectMapper objectMapper;

    private static final String ADMIN_RAW_KEY = "nhub_ADMIN_TOKEN_FOR_INTEGRATION_TESTS";
    private static final String NOTIFICATION_RAW_KEY = "nhub_NOTIFICATION_TOKEN_FOR_INTEGRATION_TESTS";
    private static final String EXPIRED_RAW_KEY = "nhub_EXPIRED_TOKEN_FOR_INTEGRATION_TESTS";

    @BeforeEach
    void setUp() {
        jpaApiKeyRepository.deleteAll();

        // 1. Insertar llave ADMIN valida (valida por 10 dias)
        ApiKeyEntity adminEntity = new ApiKeyEntity(
            null,
            passwordEncoder.encode(ADMIN_RAW_KEY),
            Role.ADMIN,
            LocalDateTime.now(),
            LocalDateTime.now().plusDays(10)
        );
        jpaApiKeyRepository.save(adminEntity);

        // 2. Insertar llave NOTIFICATION valida (valida por 10 dias)
        ApiKeyEntity notificationEntity = new ApiKeyEntity(
            null,
            passwordEncoder.encode(NOTIFICATION_RAW_KEY),
            Role.NOTIFICATION,
            LocalDateTime.now(),
            LocalDateTime.now().plusDays(10)
        );
        jpaApiKeyRepository.save(notificationEntity);

        // 3. Insertar llave ADMIN expirada (hace 5 dias)
        ApiKeyEntity expiredEntity = new ApiKeyEntity(
            null,
            passwordEncoder.encode(EXPIRED_RAW_KEY),
            Role.ADMIN,
            LocalDateTime.now().minusDays(10),
            LocalDateTime.now().minusDays(5)
        );
        jpaApiKeyRepository.save(expiredEntity);
    }

    @Test
    void whenCallEndpointWithoutApiKeyHeader_shouldReturn401Unauthorized() throws Exception {
        ApiKeyRequest requestBody = new ApiKeyRequest("NOTIFICATION");

        mockMvc.perform(post("/api/v1/apikeys")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("No autorizado"))
                .andExpect(jsonPath("$.detail", containsString("Se requiere una API Key activa y valida")));
    }

    @Test
    void whenCallEndpointWithInvalidApiKeyHeader_shouldReturn401Unauthorized() throws Exception {
        ApiKeyRequest requestBody = new ApiKeyRequest("NOTIFICATION");

        mockMvc.perform(post("/api/v1/apikeys")
                .header("X-API-KEY", "nhub_invalid_key_value_1234567890")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void whenCallEndpointWithExpiredApiKeyHeader_shouldReturn401Unauthorized() throws Exception {
        ApiKeyRequest requestBody = new ApiKeyRequest("NOTIFICATION");

        mockMvc.perform(post("/api/v1/apikeys")
                .header("X-API-KEY", EXPIRED_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void whenCallAdminEndpointWithNotificationApiKeyRole_shouldReturn403Forbidden() throws Exception {
        ApiKeyRequest requestBody = new ApiKeyRequest("NOTIFICATION");

        mockMvc.perform(post("/api/v1/apikeys")
                .header("X-API-KEY", NOTIFICATION_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Prohibido"))
                .andExpect(jsonPath("$.detail", containsString("Privilegios insuficientes")));
    }

    @Test
    void whenCallAdminEndpointWithAdminApiKeyRoleAndValidBody_shouldCreateNewApiKey() throws Exception {
        ApiKeyRequest requestBody = new ApiKeyRequest("NOTIFICATION");

        mockMvc.perform(post("/api/v1/apikeys")
                .header("X-API-KEY", ADMIN_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rawApiKey", startsWith("nhub_")))
                .andExpect(jsonPath("$.rawApiKey", hasLength(37)))
                .andExpect(jsonPath("$.role").value("NOTIFICATION"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.expiresAt").exists());
    }

    @Test
    void whenCallAdminEndpointWithAdminApiKeyRoleAndInvalidBodyRole_shouldReturn400BadRequest() throws Exception {
        ApiKeyRequest requestBody = new ApiKeyRequest("INVALID_ROLE");

        mockMvc.perform(post("/api/v1/apikeys")
                .header("X-API-KEY", ADMIN_RAW_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestBody)))
                .andExpect(status().isBadRequest());
    }
}
