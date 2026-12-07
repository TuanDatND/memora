package com.tuandatswe.memora.knowledge.document;

import com.tuandatswe.memora.knowledge.common.InvalidRequestException;
import com.tuandatswe.memora.knowledge.common.ResourceNotFoundException;
import com.tuandatswe.memora.knowledge.config.UploadProperties;
import com.tuandatswe.memora.knowledge.workspace.WorkspaceService;
import io.minio.StatObjectResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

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
    public DocumentDtos.CreateUploadUrlResponse requestUploadUrl(
            UUID workspaceId,
            UUID ownerId,
            DocumentDtos.CreateUploadUrlRequest request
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
        return new DocumentDtos.CreateUploadUrlResponse(
                documentId,
                storageKey,
                uploadUrl,
                minioStorageService.presignedExpirySeconds()
        );
    }

    @Transactional
    public DocumentDtos.DocumentResponse confirmUpload(UUID workspaceId, UUID documentId, UUID ownerId) {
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
        return DocumentDtos.DocumentResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<DocumentDtos.DocumentResponse> listDocuments(UUID workspaceId, UUID ownerId) {
        workspaceService.getOwnedOrThrow(workspaceId, ownerId);
        return documentRepository.findAllByWorkspaceIdOrderByCreatedAtDesc(workspaceId)
                .stream()
                .map(DocumentDtos.DocumentResponse::from)
                .toList();
    }

    private void validateFile(DocumentDtos.CreateUploadUrlRequest request) {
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
