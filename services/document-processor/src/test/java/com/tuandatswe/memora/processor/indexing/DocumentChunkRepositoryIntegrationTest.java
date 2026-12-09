package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.processor.chunking.TextChunk;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false"
})
@Testcontainers
class DocumentChunkRepositoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(
            DockerImageName.parse("pgvector/pgvector:pg16").asCompatibleSubstituteFor("postgres")
    );

    @Autowired
    private DocumentChunkRepository chunkRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static boolean schemaInitialized = false;

    @BeforeEach
    void initSchemaOnce() throws IOException {
        if (!schemaInitialized) {
            Path migrationPath = Path.of("..", "knowledge-api", "src", "main", "resources",
                    "db", "migration", "V1__init_knowledge_schema.sql");
            String ddl = Files.readString(migrationPath);
            jdbcTemplate.execute(ddl);
            schemaInitialized = true;
        }
    }

    @Test
    void shouldMarkPendingDocumentIndexingAndNotOverwriteReadyStatus() {
        UUID wsId = insertWorkspace();
        UUID pendingDocId = insertDocument(wsId, "pending.pdf", "PENDING");
        UUID readyDocId = insertDocument(wsId, "ready.pdf", "READY");

        chunkRepository.markDocumentIndexing(pendingDocId);
        chunkRepository.markDocumentIndexing(readyDocId);

        String pendingStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM documents WHERE id = ?", String.class, pendingDocId
        );
        String readyStatus = jdbcTemplate.queryForObject(
                "SELECT status FROM documents WHERE id = ?", String.class, readyDocId
        );

        assertThat(pendingStatus).isEqualTo("INDEXING");
        assertThat(readyStatus).isEqualTo("READY");
    }

    @Test
    void shouldSaveChunksIdempotentlyAndPopulateGeneratedTsvector() {
        UUID wsId = insertWorkspace();
        UUID docId = insertDocument(wsId, "rag-spec.pdf", "INDEXING");

        List<TextChunk> chunks = List.of(
                new TextChunk(0, 1, "Transactional outbox guarantees at-least-once delivery."),
                new TextChunk(1, 2, "Hybrid search combines pgvector with PostgreSQL full-text search.")
        );
        List<float[]> vectors = List.of(unitVector(0), unitVector(1));

        // First save
        chunkRepository.saveAllChunks(wsId, docId, 1L, chunks, vectors);
        // Second save (simulating Kafka redelivery / retry) must NOT fail or duplicate rows
        chunkRepository.saveAllChunks(wsId, docId, 1L, chunks, vectors);

        Integer rowCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM document_chunks WHERE document_id = ?", Integer.class, docId
        );
        assertThat(rowCount).isEqualTo(2);

        // Verify PostgreSQL generated tsvector column works for full-text search
        Integer ftsHits = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*) FROM document_chunks
                WHERE document_id = ?
                  AND content_tsv @@ plainto_tsquery('simple', 'pgvector')
                """,
                Integer.class, docId
        );
        assertThat(ftsHits).isEqualTo(1);
    }

    private UUID insertWorkspace() {
        UUID wsId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO workspaces (id, owner_id, name) VALUES (?, ?, ?)",
                wsId, UUID.randomUUID(), "Test Workspace"
        );
        return wsId;
    }

    private UUID insertDocument(UUID wsId, String fileName, String status) {
        UUID docId = UUID.randomUUID();
        jdbcTemplate.update(
                """
                INSERT INTO documents (id, workspace_id, file_name, content_type, size_bytes, storage_key, status)
                VALUES (?, ?, ?, 'application/pdf', 1024, ?, ?)
                """,
                docId, wsId, fileName, wsId + "/" + docId + "/" + fileName, status
        );
        return docId;
    }

    private float[] unitVector(int activeIndex) {
        float[] vec = new float[768];
        vec[activeIndex] = 1.0f;
        return vec;
    }
}
