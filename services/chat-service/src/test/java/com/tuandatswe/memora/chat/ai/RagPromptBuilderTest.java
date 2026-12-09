package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.retrieval.KnowledgeSearchClient;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RagPromptBuilderTest {

    private final RagPromptBuilder builder = new RagPromptBuilder();

    @Test
    void shouldFormatNumberedCitationsWithAndWithoutPageNumbers() {
        List<KnowledgeSearchClient.RetrievedChunk> chunks = List.of(
                new KnowledgeSearchClient.RetrievedChunk(
                        UUID.randomUUID(), UUID.randomUUID(), "guide.pdf", 4, "Kafka uses partitions.", 0.92
                ),
                new KnowledgeSearchClient.RetrievedChunk(
                        UUID.randomUUID(), UUID.randomUUID(), "notes.md", null, "Redis caches answers.", 0.85
                )
        );

        String prompt = builder.buildUserPrompt("How does Kafka scale?", chunks);

        assertThat(prompt)
                .contains("[1] (file: guide.pdf, page 4)\nKafka uses partitions.")
                .contains("[2] (file: notes.md)\nRedis caches answers.")
                .contains("### Question\nHow does Kafka scale?");
        assertThat(builder.systemPrompt()).contains("Answer ONLY using the provided context");
    }
}
