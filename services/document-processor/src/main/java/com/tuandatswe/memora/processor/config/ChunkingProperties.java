package com.tuandatswe.memora.processor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.chunking")
public record ChunkingProperties(
        int chunkSizeChars,
        int overlapChars
) {
}
