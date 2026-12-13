package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.processor.chunking.TextChunk;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DocumentChunkRepository {

    private static final String MARK_INDEXING_SQL = """
            UPDATE documents
            SET status = 'INDEXING', updated_at = now()
            WHERE id = ? AND status IN ('PENDING', 'INDEXING')
            """;

    private static final String INSERT_CHUNK_SQL = """
            INSERT INTO document_chunks (
                id, workspace_id, document_id, document_version, chunk_index, page_number, content, embedding
            ) VALUES (?, ?, ?, ?, ?, ?, ?, CAST(? AS vector))
            ON CONFLICT (document_id, document_version, chunk_index) DO NOTHING
            """;

    private static final String DELETE_CHUNKS_SQL = """
            DELETE FROM document_chunks
            WHERE document_id = ?
            """;

    private static final String MARK_DELETED_SQL = """
            UPDATE documents
            SET status = 'DELETED', chunk_count = 0, updated_at = now()
            WHERE id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public void markDocumentIndexing(UUID documentId) {
        jdbcTemplate.update(MARK_INDEXING_SQL, documentId);
    }

    @Transactional
    public void saveAllChunks(
            UUID workspaceId,
            UUID documentId,
            long documentVersion,
            List<TextChunk> chunks,
            List<float[]> vectors
    ) {
        jdbcTemplate.batchUpdate(INSERT_CHUNK_SQL, chunks, 100, (ps, chunk) -> {
            float[] vector = vectors.get(chunk.chunkIndex());
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, workspaceId);
            ps.setObject(3, documentId);
            ps.setLong(4, documentVersion);
            ps.setInt(5, chunk.chunkIndex());
            if (chunk.pageNumber() != null) {
                ps.setInt(6, chunk.pageNumber());
            } else {
                ps.setNull(6, Types.INTEGER);
            }
            ps.setString(7, chunk.content());
            ps.setString(8, toPgVectorLiteral(vector));
        });
    }

    @Transactional
    public int deleteChunksAndMarkDeleted(UUID documentId) {
        int deletedChunks = jdbcTemplate.update(DELETE_CHUNKS_SQL, documentId);
        jdbcTemplate.update(MARK_DELETED_SQL, documentId);
        return deletedChunks;
    }

    private String toPgVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        sb.append(']');
        return sb.toString();
    }
}
