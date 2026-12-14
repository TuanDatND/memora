package com.tuandatswe.memora.knowledge;

import com.tuandatswe.memora.knowledge.common.InvalidRequestException;
import com.tuandatswe.memora.knowledge.common.ResourceNotFoundException;
import com.tuandatswe.memora.knowledge.document.entity.Document;
import com.tuandatswe.memora.knowledge.document.repository.DocumentRepository;
import com.tuandatswe.memora.knowledge.search.dto.InternalSearchRequest;
import com.tuandatswe.memora.knowledge.search.dto.InternalSearchResponse;
import com.tuandatswe.memora.knowledge.search.service.SearchService;
import com.tuandatswe.memora.knowledge.workspace.dto.CreateWorkspaceRequest;
import com.tuandatswe.memora.knowledge.workspace.dto.WorkspaceResponse;
import com.tuandatswe.memora.knowledge.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "memora.outbox.relay-enabled=false"
})
@Testcontainers
class KnowledgeVectorSearchIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private WorkspaceService workspaceService;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private SearchService searchService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldIsolateWorkspacesByOwner() {
        UUID ownerA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();

        WorkspaceResponse wsA = workspaceService.create(
                ownerA, new CreateWorkspaceRequest("Owner A Docs")
        );

        assertThat(workspaceService.listByOwner(ownerA))
                .extracting(WorkspaceResponse::id)
                .contains(wsA.id());
        assertThat(workspaceService.listByOwner(ownerB))
                .extracting(WorkspaceResponse::id)
                .doesNotContain(wsA.id());
        assertThatThrownBy(() -> workspaceService.getOwnedOrThrow(wsA.id(), ownerB))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void shouldRankByCosineSimilarityAndFilterWorkspaceAndReadyStatus() {
        UUID owner = UUID.randomUUID();
        UUID ws1 = workspaceService.create(owner, new CreateWorkspaceRequest("WS 1")).id();
        UUID ws2 = workspaceService.create(owner, new CreateWorkspaceRequest("WS 2")).id();

        Instant now = Instant.now();

        // 1. READY document in ws1
        Document readyDocWs1 = new Document(
                UUID.randomUUID(), ws1, "kafka-guide.pdf", "application/pdf", 1024L,
                ws1 + "/doc1/kafka-guide.pdf", now
        );
        readyDocWs1.markPending(1024L, now);
        readyDocWs1.markReady(2, "text-embedding-004", now);
        documentRepository.saveAndFlush(readyDocWs1);

        // 2. PENDING document in ws1 (must NOT be returned by search)
        Document pendingDocWs1 = new Document(
                UUID.randomUUID(), ws1, "not-ready.pdf", "application/pdf", 512L,
                ws1 + "/doc2/not-ready.pdf", now
        );
        pendingDocWs1.markPending(512L, now);
        documentRepository.saveAndFlush(pendingDocWs1);

        // 3. READY document in ws2 (must NOT leak into ws1 search)
        Document readyDocWs2 = new Document(
                UUID.randomUUID(), ws2, "other-ws.pdf", "application/pdf", 512L,
                ws2 + "/doc3/other-ws.pdf", now
        );
        readyDocWs2.markPending(512L, now);
        readyDocWs2.markReady(1, "text-embedding-004", now);
        documentRepository.saveAndFlush(readyDocWs2);

        // Insert chunks with real 768-dim vectors into pgvector
        String vecAxis0 = basisVectorLiteral(0); // identical to query vector
        String vecAxis1 = basisVectorLiteral(1); // orthogonal to query vector

        insertChunk(ws1, readyDocWs1.getId(), 0, 1, "Exact match chunk on Kafka partitions.", vecAxis0);
        insertChunk(ws1, readyDocWs1.getId(), 1, 2, "Unrelated chunk on CSS flexbox.", vecAxis1);
        insertChunk(ws1, pendingDocWs1.getId(), 0, 1, "Pending doc chunk should be hidden.", vecAxis0);
        insertChunk(ws2, readyDocWs2.getId(), 0, 1, "Other workspace chunk must not leak.", vecAxis0);

        // Query ws1 with unit vector along axis 0
        List<Double> queryVector = basisVector(0);
        InternalSearchResponse response = searchService.search(
                ws1, new InternalSearchRequest("Kafka partitions", queryVector, 5)
        );

        assertThat(response.chunks()).hasSize(2);
        assertThat(response.chunks().get(0).fileName()).isEqualTo("kafka-guide.pdf");
        assertThat(response.chunks().get(0).pageNumber()).isEqualTo(1);
        assertThat(response.chunks().get(0).content()).contains("Exact match chunk");
        // Appears rank 1 in both vector and FTS -> RRF score = 1/61 + 1/61 ~= 0.03279
        assertThat(response.chunks().get(0).score()).isGreaterThan(response.chunks().get(1).score());
        assertThat(response.chunks().get(0).score()).isGreaterThan(0.03);

        assertThat(response.chunks().get(1).pageNumber()).isEqualTo(2);
        assertThat(response.chunks().get(1).score()).isLessThan(0.02);
    }

    @Test
    void shouldRejectInvalidVectorDimensions() {
        UUID wsId = UUID.randomUUID();
        List<Double> wrongDimVector = List.of(0.1, 0.2, 0.3);

        assertThatThrownBy(() -> searchService.search(
                wsId, new InternalSearchRequest("test", wrongDimVector, 5)
        ))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("768");
    }

    private void insertChunk(UUID wsId, UUID docId, int index, int page, String content, String vectorLiteral) {
        jdbcTemplate.update(
                """
                INSERT INTO document_chunks (id, workspace_id, document_id, document_version, chunk_index, page_number, content, embedding)
                VALUES (?, ?, ?, 1, ?, ?, ?, CAST(? AS vector))
                """,
                UUID.randomUUID(), wsId, docId, index, page, content, vectorLiteral
        );
    }

    private List<Double> basisVector(int activeIndex) {
        List<Double> vec = new ArrayList<>(768);
        for (int i = 0; i < 768; i++) {
            vec.add(i == activeIndex ? 1.0 : 0.0);
        }
        return vec;
    }

    private String basisVectorLiteral(int activeIndex) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < 768; i++) {
            if (i > 0) sb.append(',');
            sb.append(i == activeIndex ? "1.0" : "0.0");
        }
        sb.append(']');
        return sb.toString();
    }
}
