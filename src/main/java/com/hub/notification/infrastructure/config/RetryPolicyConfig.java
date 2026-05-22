package com.hub.notification.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Exposes retry policy configuration from application.properties (NFR-02).
 * Default values: max-attempts=3, delay-seconds=300.
 */
@Component
public class RetryPolicyConfig {

    private final int defaultMaxAttempts;
    private final int defaultDelaySeconds;

    public RetryPolicyConfig(
            @Value("${notification.retry.max-attempts:3}") int defaultMaxAttempts,
            @Value("${notification.retry.delay-seconds:300}") int defaultDelaySeconds) {
        this.defaultMaxAttempts = defaultMaxAttempts;
        this.defaultDelaySeconds = defaultDelaySeconds;
    }

    public int getDefaultMaxAttempts() {
        return defaultMaxAttempts;
    }

    public int getDefaultDelaySeconds() {
        return defaultDelaySeconds;
    }
}
