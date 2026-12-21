package com.tuandatswe.memora.processor.embedding;

import com.tuandatswe.memora.processor.config.OllamaProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

@Component
@ConditionalOnProperty(name = "memora.ai.embedding-provider", havingValue = "ollama")
public class OllamaEmbeddingProvider implements EmbeddingProvider {

    private final RestClient ollamaRestClient;
    private final OllamaProperties properties;

    public OllamaEmbeddingProvider(
            @Qualifier("ollamaRestClient") RestClient ollamaRestClient,
            OllamaProperties properties
    ) {
        this.ollamaRestClient = ollamaRestClient;
        this.properties = properties;
    }

    @Override
    public String modelName() {
        return properties.embeddingModel();
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        if (texts.isEmpty()) {
            return List.of();
        }

        int batchSize = Math.max(1, properties.batchSize());
        List<float[]> allVectors = new ArrayList<>(texts.size());

        for (int i = 0; i < texts.size(); i += batchSize) {
            List<String> batch = texts.subList(i, Math.min(i + batchSize, texts.size()));
            allVectors.addAll(callOllamaEmbedApi(batch));
        }
        return allVectors;
    }

    private List<float[]> callOllamaEmbedApi(List<String> batch) {
        OllamaEmbedResponse response = ollamaRestClient.post()
                .uri("/api/embed")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new OllamaEmbedRequest(properties.embeddingModel(), batch))
                .retrieve()
                .body(OllamaEmbedResponse.class);

        if (response == null || response.embeddings() == null || response.embeddings().size() != batch.size()) {
            throw new IllegalStateException("Unexpected response from Ollama /api/embed API");
        }

        return response.embeddings().stream()
                .map(this::toFloatArray)
                .toList();
    }

    private float[] toFloatArray(List<Double> values) {
        float[] arr = new float[values.size()];
        for (int i = 0; i < values.size(); i++) {
            arr[i] = values.get(i).floatValue();
        }
        return arr;
    }

    private record OllamaEmbedRequest(String model, List<String> input) {
    }

    private record OllamaEmbedResponse(List<List<Double>> embeddings) {
    }
}
