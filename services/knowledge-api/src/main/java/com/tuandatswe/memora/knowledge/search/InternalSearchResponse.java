package com.tuandatswe.memora.knowledge.search;

import java.util.List;

public record InternalSearchResponse(
        List<ChunkMatch> chunks
) {
}
