package com.tuandatswe.memora.knowledge.document;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class DocumentDtos {

    private DocumentDtos() {
    }

    public record CreateUploadUrlRequest(
            @NotBlank @Size(max = 255) String fileName,
            @NotBlank @Size(max = 100) String contentType,
            @Positive long sizeBytes
    ) {
    }

    public record CreateUploadUrlResponse(
            UUID documentId,
            String storageKey,
            String uploadUrl,
            int expiresInSeconds
    ) {
    }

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
}
