package com.tuandatswe.memora.knowledge.workspace.service;

import com.tuandatswe.memora.knowledge.common.ResourceNotFoundException;
import com.tuandatswe.memora.knowledge.workspace.dto.CreateWorkspaceRequest;
import com.tuandatswe.memora.knowledge.workspace.dto.WorkspaceResponse;
import com.tuandatswe.memora.knowledge.workspace.entity.Workspace;
import com.tuandatswe.memora.knowledge.workspace.repository.WorkspaceRepository;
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
    public WorkspaceResponse create(UUID ownerId, CreateWorkspaceRequest request) {
        Workspace workspace = new Workspace(
                UUID.randomUUID(),
                ownerId,
                request.name().trim(),
                Instant.now()
        );
        return WorkspaceResponse.from(workspaceRepository.save(workspace));
    }

    @Transactional(readOnly = true)
    public List<WorkspaceResponse> listByOwner(UUID ownerId) {
        return workspaceRepository.findAllByOwnerIdOrderByCreatedAtDesc(ownerId)
                .stream()
                .map(WorkspaceResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Workspace getOwnedOrThrow(UUID workspaceId, UUID ownerId) {
        return workspaceRepository.findByIdAndOwnerId(workspaceId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found: " + workspaceId));
    }
}
