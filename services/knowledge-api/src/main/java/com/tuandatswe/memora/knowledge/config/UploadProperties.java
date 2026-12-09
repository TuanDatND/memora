package com.tuandatswe.memora.knowledge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "memora.upload")
public record UploadProperties(
        long maxFileSizeBytes
) {
}
