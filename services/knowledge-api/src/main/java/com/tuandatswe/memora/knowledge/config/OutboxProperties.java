package com.tuandatswe.memora.knowledge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.outbox")
public record OutboxProperties(
        boolean relayEnabled,
        long pollIntervalMs,
        int batchSize,
        int maxRetries,
        long sendTimeoutSeconds
) {
}
