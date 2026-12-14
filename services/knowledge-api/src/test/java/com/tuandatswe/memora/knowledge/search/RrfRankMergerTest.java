package com.tuandatswe.memora.knowledge.search;

import com.tuandatswe.memora.knowledge.search.dto.ChunkMatch;
import com.tuandatswe.memora.knowledge.search.service.RrfRankMerger;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class RrfRankMergerTest {

    private final RrfRankMerger merger = new RrfRankMerger();

    @Test
    void shouldBoostChunkAppearingInBothVectorAndFullTextLists() {
        ChunkMatch vectorOnlyTop1 = chunk("vector-only");
        ChunkMatch bothLists = chunk("both-lists");
        ChunkMatch ftsOnlyTop1 = chunk("fts-only");

        List<ChunkMatch> vectorMatches = List.of(vectorOnlyTop1, bothLists);
        List<ChunkMatch> ftsMatches = List.of(ftsOnlyTop1, bothLists);

        List<ChunkMatch> result = merger.merge(vectorMatches, ftsMatches, 3);

        assertThat(result).hasSize(3);
        // bothLists: 1/(60+2) + 1/(60+2) = 2/62 ~= 0.03226 > 1/61 ~= 0.01639
        assertThat(result.get(0).chunkId()).isEqualTo(bothLists.chunkId());
        assertThat(result.get(0).score()).isCloseTo(2.0 / 62.0, within(1e-6));
        assertThat(result.get(1).score()).isCloseTo(1.0 / 61.0, within(1e-6));
        assertThat(result.get(2).score()).isCloseTo(1.0 / 61.0, within(1e-6));
    }

    @Test
    void shouldFallbackGracefullyWhenFullTextListIsEmpty() {
        ChunkMatch first = chunk("first");
        ChunkMatch second = chunk("second");

        List<ChunkMatch> result = merger.merge(List.of(first, second), List.of(), 5);

        assertThat(result).extracting(ChunkMatch::chunkId)
                .containsExactly(first.chunkId(), second.chunkId());
        assertThat(result.get(0).score()).isCloseTo(1.0 / 61.0, within(1e-6));
        assertThat(result.get(1).score()).isCloseTo(1.0 / 62.0, within(1e-6));
    }

    @Test
    void shouldRespectTopKLimit() {
        ChunkMatch c1 = chunk("c1");
        ChunkMatch c2 = chunk("c2");
        ChunkMatch c3 = chunk("c3");

        assertThat(merger.merge(List.of(c1, c2, c3), List.of(), 2)).hasSize(2);
        assertThat(merger.merge(List.of(c1, c2), List.of(), 0)).isEmpty();
    }

    private ChunkMatch chunk(String content) {
        return new ChunkMatch(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "doc.pdf",
                1,
                content,
                0.5
        );
    }
}
