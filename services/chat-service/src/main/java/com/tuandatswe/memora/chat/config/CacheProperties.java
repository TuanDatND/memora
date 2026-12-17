package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.cache")
public record CacheProperties(
        boolean enabled,
        long ttlMinutes
) {
}
