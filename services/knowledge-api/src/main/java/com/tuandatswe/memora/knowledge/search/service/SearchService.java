package com.tuandatswe.memora.knowledge.search.service;

import com.tuandatswe.memora.knowledge.common.InvalidRequestException;
import com.tuandatswe.memora.knowledge.search.dto.ChunkMatch;
import com.tuandatswe.memora.knowledge.search.dto.InternalSearchRequest;
import com.tuandatswe.memora.knowledge.search.dto.InternalSearchResponse;
import com.tuandatswe.memora.knowledge.search.repository.VectorSearchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SearchService {

    private static final int EXPECTED_DIMENSIONS = 768;
    private static final int DEFAULT_TOP_K = 5;
    private static final int MAX_TOP_K = 20;

    private final VectorSearchRepository vectorSearchRepository;

    @Transactional(readOnly = true)
    public InternalSearchResponse search(UUID workspaceId, InternalSearchRequest request) {
        if (request.queryEmbedding().size() != EXPECTED_DIMENSIONS) {
            throw new InvalidRequestException(
                    "Expected queryEmbedding of " + EXPECTED_DIMENSIONS
                            + " dimensions, got " + request.queryEmbedding().size()
            );
        }

        int topK = request.topK() == null
                ? DEFAULT_TOP_K
                : Math.min(Math.max(request.topK(), 1), MAX_TOP_K);

        String vectorLiteral = toPgVectorLiteral(request.queryEmbedding());
        List<ChunkMatch> matches = vectorSearchRepository.searchByVector(workspaceId, vectorLiteral, topK);
        return new InternalSearchResponse(matches);
    }

    private String toPgVectorLiteral(List<Double> vector) {
        StringBuilder sb = new StringBuilder(vector.size() * 10);
        sb.append('[');
        for (int i = 0; i < vector.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector.get(i));
        }
        sb.append(']');
        return sb.toString();
    }
}
