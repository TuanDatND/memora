package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.ChatProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

@Component
public class GeminiQueryEmbeddingProvider implements QueryEmbeddingProvider {

    private final RestClient geminiRestClient;
    private final ChatProperties.GeminiProperties properties;

    public GeminiQueryEmbeddingProvider(
            @Qualifier("geminiRestClient") RestClient geminiRestClient,
            ChatProperties.GeminiProperties properties
    ) {
        this.geminiRestClient = geminiRestClient;
        this.properties = properties;
    }

    @Override
    public List<Double> embedQuery(String query) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY is not configured");
        }

        String modelPath = "models/" + properties.embeddingModel();
        EmbedRequest request = new EmbedRequest(
                modelPath,
                new Content(List.of(new Part(query))),
                "RETRIEVAL_QUERY",
                properties.embeddingDimensions()
        );

        EmbedResponse response = geminiRestClient.post()
                .uri("/v1beta/{model}:embedContent?key={apiKey}", modelPath, properties.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(EmbedResponse.class);

        if (response == null || response.embedding() == null || response.embedding().values() == null) {
            throw new IllegalStateException("Unexpected response from Gemini embedContent API");
        }
        return response.embedding().values();
    }

    private record EmbedRequest(
            String model,
            Content content,
            String taskType,
            int outputDimensionality
    ) {
    }

    private record Content(List<Part> parts) {
    }

    private record Part(String text) {
    }

    private record EmbedResponse(EmbeddingValues embedding) {
    }

    private record EmbeddingValues(List<Double> values) {
    }
}
