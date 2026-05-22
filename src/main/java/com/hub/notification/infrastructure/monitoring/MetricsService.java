package com.hub.notification.infrastructure.monitoring;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

import java.util.concurrent.TimeUnit;

@Service
public class MetricsService {

    private final MeterRegistry meterRegistry;

    public MetricsService(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    public void recordReceived(String channel, String priority) {
        Counter.builder("notification.received.total")
                .description("Total notifications received by the hub")
                .tag("channel", channel)
                .tag("priority", priority)
                .register(meterRegistry)
                .increment();
    }

    public void recordAttempt(String channel, String priority, String status) {
        Counter.builder("notification.dispatch.attempts")
                .description("Total notification dispatch attempts")
                .tag("channel", channel)
                .tag("priority", priority)
                .tag("status", status)
                .register(meterRegistry)
                .increment();
    }

    public void recordDuration(String channel, String priority, long durationMillis) {
        Timer.builder("notification.dispatch.duration")
                .description("Time taken to physically dispatch notifications")
                .tag("channel", channel)
                .tag("priority", priority)
                .register(meterRegistry)
                .record(durationMillis, TimeUnit.MILLISECONDS);
    }

    public void recordActiveRetries(int activeRetriesCount) {
        // En lugar de un gauge estático que es difícil de actualizar manualmente,
        // registramos el número de reintentos activos actuales a través de un gauge en el registry
        meterRegistry.gauge("notification.active.retries", activeRetriesCount);
    }
}
