package com.tuandatswe.memora.knowledge.workspace.dto;

import com.tuandatswe.memora.knowledge.workspace.entity.Workspace;

import java.time.Instant;
import java.util.UUID;

public record WorkspaceResponse(
        UUID id,
        UUID ownerId,
        String name,
        Instant createdAt
) {
    public static WorkspaceResponse from(Workspace workspace) {
        return new WorkspaceResponse(
                workspace.getId(),
                workspace.getOwnerId(),
                workspace.getName(),
                workspace.getCreatedAt()
        );
    }
}
