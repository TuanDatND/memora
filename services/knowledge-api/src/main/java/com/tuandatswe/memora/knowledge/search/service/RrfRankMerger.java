package com.tuandatswe.memora.knowledge.search.service;

import com.tuandatswe.memora.knowledge.search.dto.ChunkMatch;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class RrfRankMerger {

    public static final int DEFAULT_K = 60;

    public List<ChunkMatch> merge(List<ChunkMatch> vectorMatches, List<ChunkMatch> ftsMatches, int topK) {
        return merge(vectorMatches, ftsMatches, topK, DEFAULT_K);
    }

    public List<ChunkMatch> merge(List<ChunkMatch> vectorMatches, List<ChunkMatch> ftsMatches, int topK, int k) {
        if (topK <= 0) {
            return List.of();
        }

        Map<UUID, ChunkMatch> chunksById = new LinkedHashMap<>();
        Map<UUID, Double> rrfScores = new LinkedHashMap<>();

        accumulate(vectorMatches, k, chunksById, rrfScores);
        accumulate(ftsMatches, k, chunksById, rrfScores);

        return rrfScores.entrySet().stream()
                .sorted(Comparator
                        .<Map.Entry<UUID, Double>>comparingDouble(Map.Entry::getValue)
                        .reversed()
                        .thenComparing(Map.Entry::getKey))
                .limit(topK)
                .map(entry -> {
                    ChunkMatch base = chunksById.get(entry.getKey());
                    return new ChunkMatch(
                            base.chunkId(),
                            base.documentId(),
                            base.fileName(),
                            base.pageNumber(),
                            base.content(),
                            entry.getValue()
                    );
                })
                .toList();
    }

    private void accumulate(
            List<ChunkMatch> rankedList,
            int k,
            Map<UUID, ChunkMatch> chunksById,
            Map<UUID, Double> rrfScores
    ) {
        if (rankedList == null || rankedList.isEmpty()) {
            return;
        }
        for (int i = 0; i < rankedList.size(); i++) {
            ChunkMatch match = rankedList.get(i);
            int rank = i + 1;
            double contribution = 1.0 / (k + rank);
            chunksById.putIfAbsent(match.chunkId(), match);
            rrfScores.merge(match.chunkId(), contribution, Double::sum);
        }
    }
}
