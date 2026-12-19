package com.tuandatswe.memora.knowledge.search.service;

import com.tuandatswe.memora.knowledge.common.InvalidRequestException;
import com.tuandatswe.memora.knowledge.search.dto.ChunkMatch;
import com.tuandatswe.memora.knowledge.search.dto.InternalSearchRequest;
import com.tuandatswe.memora.knowledge.search.dto.InternalSearchResponse;
import com.tuandatswe.memora.knowledge.search.repository.VectorSearchRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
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
    private static final int MIN_CANDIDATE_POOL = 20;

    private final VectorSearchRepository vectorSearchRepository;
    private final RrfRankMerger rrfRankMerger;
    private final MeterRegistry meterRegistry;

    @Transactional(readOnly = true)
    public InternalSearchResponse search(UUID workspaceId, InternalSearchRequest request) {
        if (request.queryEmbedding().size() != EXPECTED_DIMENSIONS) {
            throw new InvalidRequestException(
                    "Expected queryEmbedding of " + EXPECTED_DIMENSIONS
                            + " dimensions, got " + request.queryEmbedding().size()
            );
        }

        Timer.Sample sample = Timer.start(meterRegistry);
        try {
            int topK = request.topK() == null
                    ? DEFAULT_TOP_K
                    : Math.min(Math.max(request.topK(), 1), MAX_TOP_K);
            int candidateLimit = Math.max(MIN_CANDIDATE_POOL, topK * 4);

            String vectorLiteral = toPgVectorLiteral(request.queryEmbedding());
            List<ChunkMatch> vectorMatches = vectorSearchRepository.searchByVector(workspaceId, vectorLiteral, candidateLimit);

            List<ChunkMatch> ftsMatches = (request.queryText() != null && !request.queryText().isBlank())
                    ? vectorSearchRepository.searchByFullText(workspaceId, request.queryText().trim(), candidateLimit)
                    : List.of();

            List<ChunkMatch> fused = rrfRankMerger.merge(vectorMatches, ftsMatches, topK);
            return new InternalSearchResponse(fused);
        } finally {
            sample.stop(Timer.builder("rag.retrieval.duration")
                    .description("Duration of hybrid vector + full-text retrieval")
                    .register(meterRegistry));
        }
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
