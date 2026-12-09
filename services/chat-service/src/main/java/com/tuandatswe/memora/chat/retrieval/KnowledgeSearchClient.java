package com.tuandatswe.memora.chat.retrieval;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

@Component
public class KnowledgeSearchClient {

    private final RestClient knowledgeRestClient;

    public KnowledgeSearchClient(@Qualifier("knowledgeRestClient") RestClient knowledgeRestClient) {
        this.knowledgeRestClient = knowledgeRestClient;
    }

    public List<RetrievedChunk> search(UUID workspaceId, String queryText, List<Double> queryEmbedding, int topK) {
        SearchRequest request = new SearchRequest(queryText, queryEmbedding, topK);

        SearchResponse response = knowledgeRestClient.post()
                .uri("/internal/v1/workspaces/{workspaceId}/search", workspaceId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(SearchResponse.class);

        if (response == null || response.chunks() == null) {
            return List.of();
        }
        return response.chunks();
    }

    private record SearchRequest(
            String queryText,
            List<Double> queryEmbedding,
            int topK
    ) {
    }

    private record SearchResponse(
            List<RetrievedChunk> chunks
    ) {
    }

    public record RetrievedChunk(
            UUID chunkId,
            UUID documentId,
            String fileName,
            Integer pageNumber,
            String content,
            double score
    ) {
    }
}
