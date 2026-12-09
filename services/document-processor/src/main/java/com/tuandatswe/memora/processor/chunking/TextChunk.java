package com.tuandatswe.memora.processor.chunking;

public record TextChunk(
        int chunkIndex,
        Integer pageNumber,
        String content
) {
}
