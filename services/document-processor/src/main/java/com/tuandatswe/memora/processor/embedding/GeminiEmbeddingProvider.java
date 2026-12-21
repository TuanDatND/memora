package com.tuandatswe.memora.processor.embedding;

import com.tuandatswe.memora.processor.config.GeminiProperties;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;

@Component
@ConditionalOnProperty(name = "memora.ai.embedding-provider", havingValue = "gemini", matchIfMissing = true)
public class GeminiEmbeddingProvider implements EmbeddingProvider {

    private final RestClient geminiRestClient;
    private final GeminiProperties properties;

    public GeminiEmbeddingProvider(
            @Qualifier("geminiRestClient") RestClient geminiRestClient,
            GeminiProperties properties
    ) {
        this.geminiRestClient = geminiRestClient;
        this.properties = properties;
    }

    @Override
    public String modelName() {
        return properties.embeddingModel();
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        if (properties.apiKey() == null || properties.apiKey().isBlank()) {
            throw new IllegalStateException("GEMINI_API_KEY is not configured");
        }
        if (texts.isEmpty()) {
            return List.of();
        }

        int batchSize = Math.max(1, properties.batchSize());
        List<float[]> allVectors = new ArrayList<>(texts.size());

        for (int i = 0; i < texts.size(); i += batchSize) {
            List<String> batch = texts.subList(i, Math.min(i + batchSize, texts.size()));
            allVectors.addAll(callBatchEmbedApi(batch));
        }
        return allVectors;
    }

    private List<float[]> callBatchEmbedApi(List<String> batch) {
        String modelPath = "models/" + properties.embeddingModel();
        List<EmbedRequestItem> requests = batch.stream()
                .map(text -> new EmbedRequestItem(
                        modelPath,
                        new Content(List.of(new Part(text))),
                        "RETRIEVAL_DOCUMENT",
                        properties.embeddingDimensions()
                ))
                .toList();

        BatchEmbedResponse response = geminiRestClient.post()
                .uri("/v1beta/models/{model}:batchEmbedContents?key={apiKey}", properties.embeddingModel(), properties.apiKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(new BatchEmbedRequest(requests))
                .retrieve()
                .body(BatchEmbedResponse.class);

        if (response == null || response.embeddings() == null || response.embeddings().size() != batch.size()) {
            throw new IllegalStateException("Unexpected response from Gemini batchEmbedContents API");
        }

        return response.embeddings().stream()
                .map(EmbeddingValues::toFloatArray)
                .toList();
    }

    private record BatchEmbedRequest(List<EmbedRequestItem> requests) {
    }

    private record EmbedRequestItem(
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

    private record BatchEmbedResponse(List<EmbeddingValues> embeddings) {
    }

    private record EmbeddingValues(List<Double> values) {
        float[] toFloatArray() {
            float[] arr = new float[values.size()];
            for (int i = 0; i < values.size(); i++) {
                arr[i] = values.get(i).floatValue();
            }
            return arr;
        }
    }
}
