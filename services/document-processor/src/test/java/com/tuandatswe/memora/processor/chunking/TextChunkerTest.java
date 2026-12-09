package com.tuandatswe.memora.processor.chunking;

import com.tuandatswe.memora.processor.config.ProcessorProperties;
import com.tuandatswe.memora.processor.parsing.PageContent;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextChunkerTest {

    @Test
    void shouldSplitLongTextWithOverlapAndPreservePageNumbers() {
        TextChunker chunker = new TextChunker(new ProcessorProperties.ChunkingProperties(60, 15));
        String page1Text = "Alpha beta gamma delta epsilon zeta eta theta iota kappa lambda mu nu xi omicron.";
        String page2Text = "Second page short text.";

        List<TextChunk> chunks = chunker.chunk(List.of(
                new PageContent(1, page1Text),
                new PageContent(2, page2Text)
        ));

        assertThat(chunks.size()).isGreaterThanOrEqualTo(3);
        // Sequential chunk indices starting at 0
        for (int i = 0; i < chunks.size(); i++) {
            assertThat(chunks.get(i).chunkIndex()).isEqualTo(i);
        }
        // First two chunks come from page 1 and overlap
        assertThat(chunks.get(0).pageNumber()).isEqualTo(1);
        assertThat(chunks.get(1).pageNumber()).isEqualTo(1);
        String tailOfFirst = chunks.get(0).content().substring(chunks.get(0).content().length() - 10);
        assertThat(chunks.get(1).content()).contains(tailOfFirst.trim());

        // Last chunk comes from page 2
        assertThat(chunks.getLast().pageNumber()).isEqualTo(2);
        assertThat(chunks.getLast().content()).isEqualTo(page2Text);
    }

    @Test
    void shouldNormalizeWhitespaceAndSkipBlankPages() {
        TextChunker chunker = new TextChunker(new ProcessorProperties.ChunkingProperties(200, 30));

        List<TextChunk> chunks = chunker.chunk(List.of(
                new PageContent(1, "   \r\n\t  "),
                new PageContent(2, "Hello   world\r\n\r\n\r\n\r\nNext\t\tparagraph")
        ));

        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0).pageNumber()).isEqualTo(2);
        assertThat(chunks.get(0).content()).isEqualTo("Hello world\n\nNext paragraph");
    }
}
