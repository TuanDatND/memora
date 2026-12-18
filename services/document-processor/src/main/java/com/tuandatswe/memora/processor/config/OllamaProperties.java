package com.tuandatswe.memora.processor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.ai.ollama")
public record OllamaProperties(
        String baseUrl,
        String embeddingModel,
        int batchSize
) {
}
