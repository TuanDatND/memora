package com.tuandatswe.memora.events;

import java.util.UUID;

public record DocumentDeletedPayload(
        UUID documentId,
        UUID workspaceId,
        String storageKey
) {
    public static final String EVENT_TYPE = "DOCUMENT_DELETED";
}
