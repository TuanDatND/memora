package com.tuandatswe.memora.events;

import java.time.Instant;
import java.util.UUID;

public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        T payload
) {
    public static final int CURRENT_SCHEMA_VERSION = 1;

    public static <T> EventEnvelope<T> of(String eventType, T payload) {
        return new EventEnvelope<>(
                UUID.randomUUID(),
                eventType,
                CURRENT_SCHEMA_VERSION,
                Instant.now(),
                payload
        );
    }
}
