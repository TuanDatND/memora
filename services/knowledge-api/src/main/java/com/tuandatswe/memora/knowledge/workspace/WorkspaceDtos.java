package com.tuandatswe.memora.knowledge.workspace;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public final class WorkspaceDtos {

    private WorkspaceDtos() {
    }

    public record CreateWorkspaceRequest(
            @NotBlank @Size(max = 120) String name
    ) {
    }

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
}
