package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

public final class ChatProperties {

    private ChatProperties() {
    }

    @ConfigurationProperties(prefix = "memora.knowledge-api")
    public record KnowledgeApiProperties(
            String baseUrl
    ) {
    }

    @ConfigurationProperties(prefix = "memora.rag")
    public record RagProperties(
            int topK
    ) {
    }

    @ConfigurationProperties(prefix = "memora.ai.gemini")
    public record GeminiProperties(
            String apiKey,
            String baseUrl,
            String embeddingModel,
            int embeddingDimensions,
            String chatModel
    ) {
    }
}
