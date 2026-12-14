package com.tuandatswe.memora.knowledge.search.repository;

import com.tuandatswe.memora.knowledge.search.dto.ChunkMatch;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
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

    private static final String FULL_TEXT_SEARCH_SQL = """
            SELECT c.id AS chunk_id,
                   c.document_id,
                   d.file_name,
                   c.page_number,
                   c.content,
                   ts_rank_cd(c.content_tsv, plainto_tsquery('simple', ?)) AS score
            FROM document_chunks c
            JOIN documents d ON d.id = c.document_id
            WHERE c.workspace_id = ?
              AND d.status = 'READY'
              AND c.content_tsv @@ plainto_tsquery('simple', ?)
            ORDER BY score DESC
            LIMIT ?
            """;

    private static final RowMapper<ChunkMatch> CHUNK_ROW_MAPPER = (rs, rowNum) -> {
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
    };

    private final JdbcTemplate jdbcTemplate;

    public List<ChunkMatch> searchByVector(UUID workspaceId, String vectorLiteral, int limit) {
        return jdbcTemplate.query(
                VECTOR_SEARCH_SQL,
                CHUNK_ROW_MAPPER,
                vectorLiteral,
                workspaceId,
                vectorLiteral,
                limit
        );
    }

    public List<ChunkMatch> searchByFullText(UUID workspaceId, String queryText, int limit) {
        return jdbcTemplate.query(
                FULL_TEXT_SEARCH_SQL,
                CHUNK_ROW_MAPPER,
                queryText,
                workspaceId,
                queryText,
                limit
        );
    }
}
