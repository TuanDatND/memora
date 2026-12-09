package com.tuandatswe.memora.knowledge.search;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/workspaces/{workspaceId}/search")
@RequiredArgsConstructor
public class InternalSearchController {

    private final SearchService searchService;

    @PostMapping
    public SearchDtos.InternalSearchResponse search(
            @PathVariable UUID workspaceId,
            @Valid @RequestBody SearchDtos.InternalSearchRequest request
    ) {
        return searchService.search(workspaceId, request);
    }
}
