package com.hub.notification.infrastructure.web;

import com.hub.notification.domain.ApiKey;
import com.hub.notification.domain.ApiKeyRepository;
import com.hub.notification.domain.Role;
import com.hub.notification.infrastructure.web.dto.ApiKeyRequest;
import com.hub.notification.infrastructure.web.dto.ApiKeyResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.SecureRandom;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/v1/apikeys")
public class ApiKeyController {

    private static final String CHARACTERS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
    private static final int KEY_LENGTH = 32;
    private static final String PREFIX = "nhub_";

    private final ApiKeyRepository apiKeyRepository;
    private final PasswordEncoder passwordEncoder;

    public ApiKeyController(ApiKeyRepository apiKeyRepository, PasswordEncoder passwordEncoder) {
        this.apiKeyRepository = apiKeyRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @PostMapping
    public ResponseEntity<ApiKeyResponse> createApiKey(@Valid @RequestBody ApiKeyRequest request) {
        String rawKey = generateSecureKey();
        String encryptedKey = passwordEncoder.encode(rawKey);
        Role role = Role.valueOf(request.role());

        LocalDateTime now = LocalDateTime.now();
        // Las llaves dinamicas tienen validez de 10 dias (segundo parrafo de RF-03)
        LocalDateTime expiresAt = now.plusDays(10);

        ApiKey apiKey = new ApiKey(
            null,
            encryptedKey,
            role,
            now,
            expiresAt
        );

        apiKeyRepository.save(apiKey);

        ApiKeyResponse response = new ApiKeyResponse(
            rawKey,
            role.name(),
            now,
            expiresAt
        );

        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    private String generateSecureKey() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(PREFIX);
        for (int i = 0; i < KEY_LENGTH; i++) {
            int index = random.nextInt(CHARACTERS.length());
            sb.append(CHARACTERS.charAt(index));
        }
        return sb.toString();
    }
}
