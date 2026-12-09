package com.tuandatswe.memora.chat.conversation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ChatDtos {

    private ChatDtos() {
    }

    public record CreateConversationRequest(
            @NotBlank @Size(max = 200) String title
    ) {
    }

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

    public record AskQuestionRequest(
            @NotBlank @Size(max = 4000) String question
    ) {
    }

    public record Citation(
            int index,
            UUID documentId,
            String fileName,
            Integer pageNumber,
            String snippet
    ) {
    }

    public record AskQuestionResponse(
            UUID messageId,
            String answer,
            List<Citation> citations,
            String modelUsed,
            boolean cacheHit,
            int latencyMs
    ) {
    }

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
}
