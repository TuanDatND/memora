package com.tuandatswe.memora.processor.config;

import io.minio.MinioClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties({
        MinioProperties.class,
        ChunkingProperties.class,
        GeminiProperties.class,
        OllamaProperties.class
})
public class ProcessorConfig {

    @Bean
    public MinioClient minioClient(MinioProperties properties) {
        return MinioClient.builder()
                .endpoint(properties.endpoint())
                .credentials(properties.accessKey(), properties.secretKey())
                .build();
    }

    @Bean
    public RestClient geminiRestClient(
            RestClient.Builder builder,
            GeminiProperties properties
    ) {
        return builder.clone()
                .baseUrl(properties.baseUrl())
                .build();
    }

    @Bean
    public RestClient ollamaRestClient(
            RestClient.Builder builder,
            OllamaProperties properties
    ) {
        return builder.clone()
                .baseUrl(properties.baseUrl())
                .build();
    }
}
