package com.tuandatswe.memora.events;

import java.util.UUID;

public record DocumentUploadedPayload(
        UUID documentId,
        UUID workspaceId,
        long documentVersion,
        String storageKey,
        String contentType,
        String fileName
) {
    public static final String EVENT_TYPE = "DOCUMENT_UPLOADED";
}
