package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.knowledge-api")
public record KnowledgeApiProperties(
        String baseUrl
) {
}
