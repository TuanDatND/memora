package com.tuandatswe.memora.chat.conversation.dto;

import com.tuandatswe.memora.chat.conversation.entity.MessageRole;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MessageResponse(
        UUID id,
        MessageRole role,
        String content,
        List<Citation> citations,
        String modelUsed,
        Integer latencyMs,
        Instant createdAt
) {
}
