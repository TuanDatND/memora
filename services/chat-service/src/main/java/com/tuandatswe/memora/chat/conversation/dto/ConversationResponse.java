package com.tuandatswe.memora.chat.conversation.dto;

import com.tuandatswe.memora.chat.conversation.entity.Conversation;

import java.time.Instant;
import java.util.UUID;

public record ConversationResponse(
        UUID id,
        UUID workspaceId,
        UUID ownerId,
        String title,
        Instant createdAt,
        Instant updatedAt
) {
    public static ConversationResponse from(Conversation c) {
        return new ConversationResponse(
                c.getId(),
                c.getWorkspaceId(),
                c.getOwnerId(),
                c.getTitle(),
                c.getCreatedAt(),
                c.getUpdatedAt()
        );
    }
}
