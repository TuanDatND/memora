package com.tuandatswe.memora.chat.retrieval;

import java.util.UUID;

public record RetrievedChunk(
        UUID chunkId,
        UUID documentId,
        String fileName,
        Integer pageNumber,
        String content,
        double score
) {
}
