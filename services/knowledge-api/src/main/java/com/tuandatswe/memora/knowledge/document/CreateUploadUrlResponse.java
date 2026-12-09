package com.tuandatswe.memora.knowledge.document;

import java.util.UUID;

public record CreateUploadUrlResponse(
        UUID documentId,
        String storageKey,
        String uploadUrl,
        int expiresInSeconds
) {
}
