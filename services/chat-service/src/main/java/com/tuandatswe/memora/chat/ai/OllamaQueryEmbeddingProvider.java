package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.config.OllamaProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;

@Component
@ConditionalOnProperty(name = "memora.ai.embedding-provider", havingValue = "ollama")
public class OllamaQueryEmbeddingProvider implements QueryEmbeddingProvider {

    private final RestClient ollamaRestClient;
    private final OllamaProperties properties;

    public OllamaQueryEmbeddingProvider(
            @Qualifier("ollamaRestClient") RestClient ollamaRestClient,
            OllamaProperties properties
    ) {
        this.ollamaRestClient = ollamaRestClient;
        this.properties = properties;
    }

    @Override
    public List<Double> embedQuery(String query) {
        OllamaEmbedResponse response = ollamaRestClient.post()
                .uri("/api/embed")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new OllamaEmbedRequest(properties.embeddingModel(), query))
                .retrieve()
                .body(OllamaEmbedResponse.class);

        if (response == null || response.embeddings() == null || response.embeddings().isEmpty()) {
            throw new IllegalStateException("Unexpected response from Ollama /api/embed API");
        }
        return response.embeddings().getFirst();
    }

    private record OllamaEmbedRequest(String model, String input) {
    }

    private record OllamaEmbedResponse(List<List<Double>> embeddings) {
    }
}
