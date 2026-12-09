package com.tuandatswe.memora.knowledge.search.dto;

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
