package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.ai.ollama")
public record OllamaProperties(
        String baseUrl,
        String embeddingModel,
        String chatModel
) {
}
