package com.tuandatswe.memora.knowledge.search.repository;

import com.tuandatswe.memora.knowledge.search.dto.ChunkMatch;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class VectorSearchRepository {

    private static final String VECTOR_SEARCH_SQL = """
            SELECT c.id AS chunk_id,
                   c.document_id,
                   d.file_name,
                   c.page_number,
                   c.content,
                   1 - (c.embedding <=> CAST(? AS vector)) AS score
            FROM document_chunks c
            JOIN documents d ON d.id = c.document_id
            WHERE c.workspace_id = ?
              AND d.status = 'READY'
            ORDER BY c.embedding <=> CAST(? AS vector)
            LIMIT ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public List<ChunkMatch> searchByVector(UUID workspaceId, String vectorLiteral, int topK) {
        return jdbcTemplate.query(
                VECTOR_SEARCH_SQL,
                (rs, rowNum) -> {
                    int pageRaw = rs.getInt("page_number");
                    Integer pageNumber = rs.wasNull() ? null : pageRaw;
                    return new ChunkMatch(
                            rs.getObject("chunk_id", UUID.class),
                            rs.getObject("document_id", UUID.class),
                            rs.getString("file_name"),
                            pageNumber,
                            rs.getString("content"),
                            rs.getDouble("score")
                    );
                },
                vectorLiteral,
                workspaceId,
                vectorLiteral,
                topK
        );
    }
}
