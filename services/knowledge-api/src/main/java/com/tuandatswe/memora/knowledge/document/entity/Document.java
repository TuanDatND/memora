package com.tuandatswe.memora.knowledge.document.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Document {

    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "storage_key", nullable = false, unique = true)
    private String storageKey;

    @Column(name = "sha256_checksum", length = 64)
    private String sha256Checksum;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private DocumentStatus status;

    @Column(name = "chunk_count", nullable = false)
    private int chunkCount;

    @Column(name = "embedding_model", length = 100)
    private String embeddingModel;

    @Column(name = "error_message")
    private String errorMessage;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Document(
            UUID id,
            UUID workspaceId,
            String fileName,
            String contentType,
            long sizeBytes,
            String storageKey,
            Instant now
    ) {
        this.id = id;
        this.workspaceId = workspaceId;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sizeBytes = sizeBytes;
        this.storageKey = storageKey;
        this.status = DocumentStatus.UPLOADING;
        this.chunkCount = 0;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markPending(long actualSizeBytes, Instant now) {
        if (this.status != DocumentStatus.UPLOADING) {
            throw new IllegalStateException("Cannot confirm document in status: " + this.status);
        }
        this.sizeBytes = actualSizeBytes;
        this.status = DocumentStatus.PENDING;
        this.updatedAt = now;
    }

    public void markReady(int chunkCount, String embeddingModel, Instant now) {
        this.status = DocumentStatus.READY;
        this.chunkCount = chunkCount;
        this.embeddingModel = embeddingModel;
        this.errorMessage = null;
        this.updatedAt = now;
    }

    public void markFailed(String errorMessage, Instant now) {
        this.status = DocumentStatus.FAILED;
        this.errorMessage = errorMessage;
        this.updatedAt = now;
    }

    public void markDeleting(Instant now) {
        if (this.status == DocumentStatus.DELETED) {
            throw new IllegalStateException("Document is already deleted");
        }
        this.status = DocumentStatus.DELETING;
        this.updatedAt = now;
    }
}
