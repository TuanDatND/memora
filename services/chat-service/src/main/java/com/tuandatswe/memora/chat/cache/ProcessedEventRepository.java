package com.tuandatswe.memora.chat.cache;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ProcessedEventRepository {

    private static final String TRY_INSERT_SQL = """
            INSERT INTO processed_events (event_id)
            VALUES (?)
            ON CONFLICT (event_id) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;

    public boolean tryMarkProcessed(UUID eventId) {
        int inserted = jdbcTemplate.update(TRY_INSERT_SQL, eventId);
        return inserted == 1;
    }
}
