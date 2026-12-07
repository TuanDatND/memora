package com.tuandatswe.memora.knowledge.workspace;

import com.tuandatswe.memora.knowledge.common.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;

    @Transactional
    public WorkspaceDtos.WorkspaceResponse create(UUID ownerId, WorkspaceDtos.CreateWorkspaceRequest request) {
        Workspace workspace = new Workspace(
                UUID.randomUUID(),
                ownerId,
                request.name().trim(),
                Instant.now()
        );
        return WorkspaceDtos.WorkspaceResponse.from(workspaceRepository.save(workspace));
    }

    @Transactional(readOnly = true)
    public List<WorkspaceDtos.WorkspaceResponse> listByOwner(UUID ownerId) {
        return workspaceRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId)
                .stream()
                .map(WorkspaceDtos.WorkspaceResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Workspace getOwnedOrThrow(UUID workspaceId, UUID ownerId) {
        return workspaceRepository.findByIdAndOwnerId(workspaceId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found: " + workspaceId));
    }
}
