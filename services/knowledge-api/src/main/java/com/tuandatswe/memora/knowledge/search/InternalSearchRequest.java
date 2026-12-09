package com.tuandatswe.memora.knowledge.search;

import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record InternalSearchRequest(
        String queryText,
        @NotEmpty List<Double> queryEmbedding,
        Integer topK
) {
}
