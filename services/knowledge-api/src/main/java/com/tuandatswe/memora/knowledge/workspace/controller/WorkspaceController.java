package com.tuandatswe.memora.knowledge.workspace.controller;

import com.tuandatswe.memora.knowledge.workspace.dto.CreateWorkspaceRequest;
import com.tuandatswe.memora.knowledge.workspace.dto.WorkspaceResponse;
import com.tuandatswe.memora.knowledge.workspace.service.WorkspaceService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/workspaces")
@RequiredArgsConstructor
public class WorkspaceController {

    public static final UUID DEFAULT_DEV_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final WorkspaceService workspaceService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponse create(
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId,
            @Valid @RequestBody CreateWorkspaceRequest request
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : DEFAULT_DEV_OWNER_ID;
        return workspaceService.create(resolvedOwner, request);
    }

    @GetMapping
    public List<WorkspaceResponse> list(
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : DEFAULT_DEV_OWNER_ID;
        return workspaceService.listByOwner(resolvedOwner);
    }
}
