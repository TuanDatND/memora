package com.tuandatswe.memora.chat.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties({
        ChatProperties.KnowledgeApiProperties.class,
        ChatProperties.RagProperties.class,
        ChatProperties.GeminiProperties.class
})
public class ChatConfig {

    @Bean
    public RestClient knowledgeRestClient(
            RestClient.Builder builder,
            ChatProperties.KnowledgeApiProperties properties
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));

        return builder.clone()
                .baseUrl(properties.baseUrl())
                .requestFactory(factory)
                .build();
    }

    @Bean
    public RestClient geminiRestClient(
            RestClient.Builder builder,
            ChatProperties.GeminiProperties properties
    ) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(30));

        return builder.clone()
                .baseUrl(properties.baseUrl())
                .requestFactory(factory)
                .build();
    }
}
