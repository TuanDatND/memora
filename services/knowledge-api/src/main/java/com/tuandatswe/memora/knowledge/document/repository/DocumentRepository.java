package com.tuandatswe.memora.knowledge.document.repository;

import com.tuandatswe.memora.knowledge.document.entity.Document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DocumentRepository extends JpaRepository<Document, UUID> {
    List<Document> findAllByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
    Optional<Document> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
}
