package com.tuandatswe.memora.knowledge.search;

import java.util.UUID;

public record ChunkMatch(
        UUID chunkId,
        UUID documentId,
        String fileName,
        Integer pageNumber,
        String content,
        double score
) {
}
