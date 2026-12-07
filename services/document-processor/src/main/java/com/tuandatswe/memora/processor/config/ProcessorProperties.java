package com.tuandatswe.memora.processor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

public final class ProcessorProperties {

    private ProcessorProperties() {
    }

    @ConfigurationProperties(prefix = "memora.minio")
    public record MinioProperties(
            String endpoint,
            String accessKey,
            String secretKey,
            String bucket
    ) {
    }

    @ConfigurationProperties(prefix = "memora.chunking")
    public record ChunkingProperties(
            int chunkSizeChars,
            int overlapChars
    ) {
    }

    @ConfigurationProperties(prefix = "memora.ai.gemini")
    public record GeminiProperties(
            String apiKey,
            String baseUrl,
            String embeddingModel,
            int embeddingDimensions,
            int batchSize
    ) {
    }
}
