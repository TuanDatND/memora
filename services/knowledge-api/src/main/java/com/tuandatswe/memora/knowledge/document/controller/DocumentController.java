package com.tuandatswe.memora.knowledge.document.controller;

import com.tuandatswe.memora.knowledge.document.dto.CreateUploadUrlRequest;
import com.tuandatswe.memora.knowledge.document.dto.CreateUploadUrlResponse;
import com.tuandatswe.memora.knowledge.document.dto.DocumentResponse;
import com.tuandatswe.memora.knowledge.document.dto.DocumentViewUrlResponse;
import com.tuandatswe.memora.knowledge.document.service.DocumentService;
import com.tuandatswe.memora.knowledge.workspace.controller.WorkspaceController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;

    @PostMapping("/upload-url")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateUploadUrlResponse requestUploadUrl(
            @PathVariable UUID workspaceId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId,
            @Valid @RequestBody CreateUploadUrlRequest request
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : WorkspaceController.DEFAULT_DEV_OWNER_ID;
        return documentService.requestUploadUrl(workspaceId, resolvedOwner, request);
    }

    @PostMapping("/{documentId}/confirm")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DocumentResponse confirmUpload(
            @PathVariable UUID workspaceId,
            @PathVariable UUID documentId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : WorkspaceController.DEFAULT_DEV_OWNER_ID;
        return documentService.confirmUpload(workspaceId, documentId, resolvedOwner);
    }

    @DeleteMapping("/{documentId}")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void deleteDocument(
            @PathVariable UUID workspaceId,
            @PathVariable UUID documentId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : WorkspaceController.DEFAULT_DEV_OWNER_ID;
        documentService.requestDelete(workspaceId, documentId, resolvedOwner);
    }

    @GetMapping
    public List<DocumentResponse> listDocuments(
            @PathVariable UUID workspaceId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : WorkspaceController.DEFAULT_DEV_OWNER_ID;
        return documentService.listDocuments(workspaceId, resolvedOwner);
    }

    @GetMapping("/{documentId}/view-url")
    public DocumentViewUrlResponse getViewUrl(
            @PathVariable UUID workspaceId,
            @PathVariable UUID documentId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : WorkspaceController.DEFAULT_DEV_OWNER_ID;
        return documentService.getViewUrl(workspaceId, documentId, resolvedOwner);
    }
}
