package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.resilience")
public record ResilienceProperties(
        long llmTimeoutSeconds,
        long embeddingTimeoutSeconds,
        int slidingWindowSize,
        int minimumNumberOfCalls,
        float failureRateThreshold,
        long waitDurationInOpenStateSeconds,
        int permittedCallsInHalfOpenState
) {
}
