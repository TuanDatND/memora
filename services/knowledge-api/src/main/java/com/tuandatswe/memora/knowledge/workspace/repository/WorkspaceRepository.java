package com.tuandatswe.memora.knowledge.workspace.repository;

import com.tuandatswe.memora.knowledge.workspace.entity.Workspace;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceRepository extends JpaRepository<Workspace, UUID> {
    List<Workspace> findAllByOwnerIdOrderByCreatedAtDesc(UUID ownerId);
    Optional<Workspace> findByIdAndOwnerId(UUID id, UUID ownerId);
}
