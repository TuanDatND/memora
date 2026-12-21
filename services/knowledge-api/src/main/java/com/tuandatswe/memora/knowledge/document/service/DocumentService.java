package com.tuandatswe.memora.knowledge.document.service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tuandatswe.memora.knowledge.common.InvalidRequestException;
import com.tuandatswe.memora.knowledge.common.ResourceNotFoundException;
import com.tuandatswe.memora.knowledge.config.UploadProperties;
import com.tuandatswe.memora.knowledge.document.dto.CreateUploadUrlRequest;
import com.tuandatswe.memora.knowledge.document.dto.CreateUploadUrlResponse;
import com.tuandatswe.memora.knowledge.document.dto.DocumentResponse;
import com.tuandatswe.memora.knowledge.document.dto.DocumentViewUrlResponse;
import com.tuandatswe.memora.knowledge.document.entity.Document;
import com.tuandatswe.memora.knowledge.document.entity.DocumentStatus;
import com.tuandatswe.memora.knowledge.document.messaging.DocumentEventPublisher;
import com.tuandatswe.memora.knowledge.document.repository.DocumentRepository;
import com.tuandatswe.memora.knowledge.workspace.service.WorkspaceService;

import io.minio.StatObjectResponse;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DocumentService {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".pdf", ".md", ".txt");

    private final WorkspaceService workspaceService;
    private final DocumentRepository documentRepository;
    private final MinioStorageService minioStorageService;
    private final DocumentEventPublisher eventPublisher;
    private final UploadProperties uploadProperties;

    @Transactional
    public CreateUploadUrlResponse requestUploadUrl(
            UUID workspaceId,
            UUID ownerId,
            CreateUploadUrlRequest request
    ) {
        workspaceService.getOwnedOrThrow(workspaceId, ownerId);
        validateFile(request);

        UUID documentId = UUID.randomUUID();
        String sanitizedName = sanitizeFileName(request.fileName());
        String storageKey = workspaceId + "/" + documentId + "/" + sanitizedName;

        Document document = new Document(
                documentId,
                workspaceId,
                request.fileName().trim(),
                request.contentType().trim(),
                request.sizeBytes(),
                storageKey,
                Instant.now()
        );
        documentRepository.save(document);

        String uploadUrl = minioStorageService.generatePresignedPutUrl(storageKey);
        return new CreateUploadUrlResponse(
                documentId,
                storageKey,
                uploadUrl,
                minioStorageService.presignedExpirySeconds()
        );
    }

    @Transactional
    public DocumentResponse confirmUpload(UUID workspaceId, UUID documentId, UUID ownerId) {
        workspaceService.getOwnedOrThrow(workspaceId, ownerId);

        Document document = documentRepository.findByIdAndWorkspaceId(documentId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));

        StatObjectResponse stat = minioStorageService.statObject(document.getStorageKey());
        if (stat.size() <= 0 || stat.size() > uploadProperties.maxFileSizeBytes()) {
            throw new InvalidRequestException("Uploaded file size is invalid: " + stat.size());
        }

        document.markPending(stat.size(), Instant.now());
        Document saved = documentRepository.saveAndFlush(document);

        eventPublisher.publishDocumentUploaded(saved);
        return DocumentResponse.from(saved);
    }

    @Transactional
    public void requestDelete(UUID workspaceId, UUID documentId, UUID ownerId) {
        workspaceService.getOwnedOrThrow(workspaceId, ownerId);

        Document document = documentRepository.findByIdAndWorkspaceId(documentId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));

        if (document.getStatus() == DocumentStatus.DELETING || document.getStatus() == DocumentStatus.DELETED) {
            return;
        }

        document.markDeleting(Instant.now());
        Document saved = documentRepository.saveAndFlush(document);
        eventPublisher.publishDocumentDeleted(saved);
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocuments(UUID workspaceId, UUID ownerId) {
        workspaceService.getOwnedOrThrow(workspaceId, ownerId);
        return documentRepository.findAllByWorkspaceIdAndStatusNotOrderByCreatedAtDesc(workspaceId, DocumentStatus.DELETED)
                .stream()
                .map(DocumentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DocumentViewUrlResponse getViewUrl(UUID workspaceId, UUID documentId, UUID ownerId) {
        workspaceService.getOwnedOrThrow(workspaceId, ownerId);

        Document document = documentRepository.findByIdAndWorkspaceId(documentId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found: " + documentId));

        if (document.getStatus() == DocumentStatus.DELETING || document.getStatus() == DocumentStatus.DELETED) {
            throw new ResourceNotFoundException("Document is no longer available: " + documentId);
        }

        String viewUrl = minioStorageService.generatePresignedGetUrl(
                document.getStorageKey(),
                document.getContentType()
        );
        return new DocumentViewUrlResponse(
                document.getId(),
                document.getFileName(),
                document.getContentType(),
                viewUrl,
                minioStorageService.presignedExpirySeconds()
        );
    }

    private void validateFile(CreateUploadUrlRequest request) {
        if (request.sizeBytes() > uploadProperties.maxFileSizeBytes()) {
            throw new InvalidRequestException("File exceeds maximum allowed size of "
                    + uploadProperties.maxFileSizeBytes() + " bytes");
        }
        String lower = request.fileName().trim().toLowerCase(Locale.ROOT);
        boolean allowed = ALLOWED_EXTENSIONS.stream().anyMatch(lower::endsWith);
        if (!allowed) {
            throw new InvalidRequestException("Unsupported file type. Allowed: .pdf, .md, .txt");
        }
    }

    private String sanitizeFileName(String fileName) {
        return fileName.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
