package com.tuandatswe.memora.knowledge.config;

import io.minio.MinioClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({MinioProperties.class, UploadProperties.class, OutboxProperties.class})
public class MinioConfig {

    @Bean
    public MinioClient minioClient(MinioProperties properties) {
        return MinioClient.builder()
                .endpoint(properties.endpoint())
                .credentials(properties.accessKey(), properties.secretKey())
                .build();
    }

    @Bean
    public MinioClient presignMinioClient(MinioProperties properties) {
        return MinioClient.builder()
                .endpoint(properties.resolvedPublicEndpoint())
                .region("us-east-1")
                .credentials(properties.accessKey(), properties.secretKey())
                .build();
    }
}
