package com.tuandatswe.memora.knowledge.document.dto;

import com.tuandatswe.memora.knowledge.document.entity.Document;
import com.tuandatswe.memora.knowledge.document.entity.DocumentStatus;

import java.time.Instant;
import java.util.UUID;

public record DocumentResponse(
        UUID id,
        UUID workspaceId,
        String fileName,
        String contentType,
        long sizeBytes,
        DocumentStatus status,
        int chunkCount,
        String embeddingModel,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt
) {
    public static DocumentResponse from(Document doc) {
        return new DocumentResponse(
                doc.getId(),
                doc.getWorkspaceId(),
                doc.getFileName(),
                doc.getContentType(),
                doc.getSizeBytes(),
                doc.getStatus(),
                doc.getChunkCount(),
                doc.getEmbeddingModel(),
                doc.getErrorMessage(),
                doc.getCreatedAt(),
                doc.getUpdatedAt()
        );
    }
}
