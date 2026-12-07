package com.tuandatswe.memora.processor.config;

import io.minio.MinioClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({
        ProcessorProperties.MinioProperties.class,
        ProcessorProperties.ChunkingProperties.class,
        ProcessorProperties.GeminiProperties.class
})
public class ProcessorConfig {

    @Bean
    public MinioClient minioClient(ProcessorProperties.MinioProperties properties) {
        return MinioClient.builder()
                .endpoint(properties.endpoint())
                .credentials(properties.accessKey(), properties.secretKey())
                .build();
    }

    @Bean
    public RestClient geminiRestClient(
            RestClient.Builder builder,
            ProcessorProperties.GeminiProperties properties
    ) {
        return builder
                .baseUrl(properties.baseUrl())
                .build();
    }
}
