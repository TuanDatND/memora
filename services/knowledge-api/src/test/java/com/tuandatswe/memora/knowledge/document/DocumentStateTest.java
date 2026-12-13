package com.tuandatswe.memora.knowledge.document;

import com.tuandatswe.memora.knowledge.document.entity.Document;
import com.tuandatswe.memora.knowledge.document.entity.DocumentStatus;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentStateTest {

    @Test
    void shouldTransitionFromUploadingToPendingToReady() {
        Instant t0 = Instant.parse("2026-12-09T10:00:00Z");
        Instant t1 = t0.plusSeconds(5);
        Instant t2 = t0.plusSeconds(20);

        Document doc = new Document(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "spec.pdf",
                "application/pdf",
                1024L,
                "ws/doc/spec.pdf",
                t0
        );

        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.UPLOADING);

        doc.markPending(2048L, t1);
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.PENDING);
        assertThat(doc.getSizeBytes()).isEqualTo(2048L);
        assertThat(doc.getUpdatedAt()).isEqualTo(t1);

        doc.markReady(12, "text-embedding-004", t2);
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.READY);
        assertThat(doc.getChunkCount()).isEqualTo(12);
        assertThat(doc.getEmbeddingModel()).isEqualTo("text-embedding-004");
        assertThat(doc.getErrorMessage()).isNull();
        assertThat(doc.getUpdatedAt()).isEqualTo(t2);
    }

    @Test
    void shouldRejectConfirmWhenAlreadyPendingOrReady() {
        Instant now = Instant.now();
        Document doc = new Document(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "notes.md",
                "text/markdown",
                500L,
                "ws/doc/notes.md",
                now
        );
        doc.markPending(500L, now);

        assertThatThrownBy(() -> doc.markPending(500L, now))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PENDING");

        doc.markReady(3, "text-embedding-004", now);
        assertThatThrownBy(() -> doc.markPending(500L, now))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("READY");
    }

    @Test
    void shouldClearPreviousErrorMessageWhenMarkedReady() {
        Instant now = Instant.now();
        Document doc = new Document(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "broken.pdf",
                "application/pdf",
                1000L,
                "ws/doc/broken.pdf",
                now
        );

        doc.markFailed("Temporary 429 rate limit", now);
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.FAILED);
        assertThat(doc.getErrorMessage()).isEqualTo("Temporary 429 rate limit");

        doc.markReady(5, "text-embedding-004", now.plusSeconds(10));
        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.READY);
        assertThat(doc.getErrorMessage()).isNull();
    }

    @Test
    void shouldTransitionToDeletingFromReady() {
        Instant now = Instant.now();
        Document doc = new Document(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "old.pdf",
                "application/pdf",
                1000L,
                "ws/doc/old.pdf",
                now
        );
        doc.markPending(1000L, now);
        doc.markReady(5, "gemini-embedding-001", now);

        Instant deletedAt = now.plusSeconds(30);
        doc.markDeleting(deletedAt);

        assertThat(doc.getStatus()).isEqualTo(DocumentStatus.DELETING);
        assertThat(doc.getUpdatedAt()).isEqualTo(deletedAt);
    }
}
