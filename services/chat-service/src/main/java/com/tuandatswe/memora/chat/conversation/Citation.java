package com.tuandatswe.memora.chat.conversation;

import java.util.UUID;

public record Citation(
        int index,
        UUID documentId,
        String fileName,
        Integer pageNumber,
        String snippet
) {
}
