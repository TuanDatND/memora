package com.tuandatswe.memora.knowledge.outbox;

import com.tuandatswe.memora.knowledge.outbox.entity.OutboxEvent;
import com.tuandatswe.memora.knowledge.outbox.entity.OutboxStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class OutboxEventTest {

    @Test
    void shouldTransitionToPublishedAndClearLastError() {
        OutboxEvent event = sampleEvent();
        event.recordFailure("temporary broker timeout", 3);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).isEqualTo("temporary broker timeout");

        Instant publishedAt = Instant.now();
        event.markPublished(publishedAt);

        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(event.getPublishedAt()).isEqualTo(publishedAt);
        assertThat(event.getLastError()).isNull();
    }

    @Test
    void shouldMarkFailedAfterReachingMaxRetriesAndTruncateLongErrors() {
        OutboxEvent event = sampleEvent();
        String longError = "x".repeat(600);

        event.recordFailure(longError, 2);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getRetryCount()).isEqualTo(1);
        assertThat(event.getLastError()).hasSize(500);

        event.recordFailure("still down", 2);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.FAILED);
        assertThat(event.getRetryCount()).isEqualTo(2);
        assertThat(event.getLastError()).isEqualTo("still down");
    }

    private OutboxEvent sampleEvent() {
        return new OutboxEvent(
                UUID.randomUUID(),
                "DOCUMENT",
                UUID.randomUUID(),
                "document.uploaded",
                "key-1",
                "DOCUMENT_UPLOADED",
                "{\"ok\":true}",
                Instant.now()
        );
    }
}
