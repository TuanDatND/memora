package com.tuandatswe.memora.chat.conversation;

import java.util.List;
import java.util.UUID;

public record AskQuestionResponse(
        UUID messageId,
        String answer,
        List<Citation> citations,
        String modelUsed,
        boolean cacheHit,
        int latencyMs
) {
}
