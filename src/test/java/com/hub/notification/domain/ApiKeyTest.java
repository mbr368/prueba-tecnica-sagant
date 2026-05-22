package com.hub.notification.domain;

import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyTest {

    @Test
    void testApiKeyProperties() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expires = now.plusDays(1);
        
        ApiKey apiKey = new ApiKey(1L, "encrypted", Role.ADMIN, now, expires);
        
        assertThat(apiKey.getId()).isEqualTo(1L);
        assertThat(apiKey.getEncryptedKey()).isEqualTo("encrypted");
        assertThat(apiKey.getRole()).isEqualTo(Role.ADMIN);
        assertThat(apiKey.getCreatedAt()).isEqualTo(now);
        assertThat(apiKey.getExpiresAt()).isEqualTo(expires);
        
        assertThat(apiKey.isExpired(now)).isFalse();
        assertThat(apiKey.isExpired(now.plusDays(2))).isTrue();
    }
}
