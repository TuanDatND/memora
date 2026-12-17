package com.tuandatswe.memora.chat.cache;

import com.tuandatswe.memora.events.DocumentDeletedPayload;
import com.tuandatswe.memora.events.DocumentProcessedPayload;
import com.tuandatswe.memora.events.EventEnvelope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceCacheInvalidationListenerTest {

    @Mock
    private ProcessedEventRepository processedEventRepository;

    @Mock
    private QaCacheService qaCacheService;

    private ObjectMapper objectMapper;
    private WorkspaceCacheInvalidationListener listener;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        listener = new WorkspaceCacheInvalidationListener(processedEventRepository, qaCacheService, objectMapper);
    }

    @Test
    void shouldInvalidateCacheWhenDocumentProcessedReady() {
        UUID wsId = UUID.randomUUID();
        EventEnvelope<DocumentProcessedPayload> event = EventEnvelope.of(
                DocumentProcessedPayload.EVENT_TYPE,
                DocumentProcessedPayload.ready(UUID.randomUUID(), wsId, 1L, 10, "gemini-embedding-001")
        );
        when(processedEventRepository.tryMarkProcessed(event.eventId())).thenReturn(true);

        listener.onDocumentProcessed(objectMapper.writeValueAsString(event));

        verify(qaCacheService).invalidateWorkspace(wsId);
    }

    @Test
    void shouldIgnoreFailedDocumentProcessedEvents() {
        UUID wsId = UUID.randomUUID();
        EventEnvelope<DocumentProcessedPayload> event = EventEnvelope.of(
                DocumentProcessedPayload.EVENT_TYPE,
                DocumentProcessedPayload.failed(UUID.randomUUID(), wsId, 1L, "Corrupt PDF")
        );

        listener.onDocumentProcessed(objectMapper.writeValueAsString(event));

        verifyNoInteractions(processedEventRepository, qaCacheService);
    }

    @Test
    void shouldSkipDuplicateDocumentDeletedEventIdempotently() {
        UUID wsId = UUID.randomUUID();
        EventEnvelope<DocumentDeletedPayload> event = EventEnvelope.of(
                DocumentDeletedPayload.EVENT_TYPE,
                new DocumentDeletedPayload(UUID.randomUUID(), wsId, "ws/doc/a.pdf")
        );
        when(processedEventRepository.tryMarkProcessed(event.eventId())).thenReturn(false);

        listener.onDocumentDeleted(objectMapper.writeValueAsString(event));

        verifyNoInteractions(qaCacheService);
    }
}
