package com.tuandatswe.memora.events;

import java.util.UUID;

public record DocumentProcessedPayload(
        UUID documentId,
        UUID workspaceId,
        long documentVersion,
        String status,
        int chunkCount,
        String embeddingModel,
        String errorMessage
) {
    public static final String EVENT_TYPE = "DOCUMENT_PROCESSED";
    public static final String STATUS_READY = "READY";
    public static final String STATUS_FAILED = "FAILED";

    public static DocumentProcessedPayload ready(
            UUID documentId,
            UUID workspaceId,
            long documentVersion,
            int chunkCount,
            String embeddingModel
    ) {
        return new DocumentProcessedPayload(
                documentId,
                workspaceId,
                documentVersion,
                STATUS_READY,
                chunkCount,
                embeddingModel,
                null
        );
    }

    public static DocumentProcessedPayload failed(
            UUID documentId,
            UUID workspaceId,
            long documentVersion,
            String errorMessage
    ) {
        return new DocumentProcessedPayload(
                documentId,
                workspaceId,
                documentVersion,
                STATUS_FAILED,
                0,
                null,
                errorMessage
        );
    }
}
