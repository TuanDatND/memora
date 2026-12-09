package com.tuandatswe.memora.knowledge.search.dto;

import java.util.List;

public record InternalSearchResponse(
        List<ChunkMatch> chunks
) {
}
