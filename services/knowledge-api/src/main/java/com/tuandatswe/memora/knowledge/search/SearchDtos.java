package com.tuandatswe.memora.knowledge.search;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;
import java.util.UUID;

public final class SearchDtos {

    private SearchDtos() {
    }

    public record InternalSearchRequest(
            String queryText,
            @NotEmpty List<Double> queryEmbedding,
            Integer topK
    ) {
    }

    public record ChunkMatch(
            UUID chunkId,
            UUID documentId,
            String fileName,
            Integer pageNumber,
            String content,
            double score
    ) {
    }

    public record InternalSearchResponse(
            List<ChunkMatch> chunks
    ) {
    }
}
