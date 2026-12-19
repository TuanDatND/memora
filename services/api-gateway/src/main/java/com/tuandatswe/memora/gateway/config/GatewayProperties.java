package com.tuandatswe.memora.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.gateway")
public record GatewayProperties(
        String knowledgeApiUrl,
        String chatServiceUrl,
        AuthProperties auth,
        RateLimitProperties rateLimit
) {
    public record AuthProperties(
            boolean enabled,
            String devOwnerId
    ) {
    }

    public record RateLimitProperties(
            boolean enabled,
            long requestsPerMinute
    ) {
    }
}
