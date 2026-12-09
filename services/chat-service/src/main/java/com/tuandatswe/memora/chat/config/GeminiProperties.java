package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.ai.gemini")
public record GeminiProperties(
        String apiKey,
        String baseUrl,
        String embeddingModel,
        int embeddingDimensions,
        String chatModel
) {
}
