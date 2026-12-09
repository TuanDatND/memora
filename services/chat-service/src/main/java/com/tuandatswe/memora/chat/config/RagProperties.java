package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.rag")
public record RagProperties(
        int topK
) {
}
