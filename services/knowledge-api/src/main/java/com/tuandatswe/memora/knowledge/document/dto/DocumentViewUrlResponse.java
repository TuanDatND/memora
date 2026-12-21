package com.tuandatswe.memora.knowledge.document.dto;

import java.util.UUID;

public record DocumentViewUrlResponse(
        UUID documentId,
        String fileName,
        String contentType,
        String viewUrl,
        int expiresInSeconds
) {
}
