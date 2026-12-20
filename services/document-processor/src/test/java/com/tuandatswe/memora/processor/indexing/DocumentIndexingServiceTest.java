package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.events.DocumentProcessedPayload;
import com.tuandatswe.memora.events.DocumentUploadedPayload;
import com.tuandatswe.memora.events.EventEnvelope;
import com.tuandatswe.memora.events.KafkaTopics;
import com.tuandatswe.memora.processor.chunking.TextChunk;
import com.tuandatswe.memora.processor.chunking.TextChunker;
import com.tuandatswe.memora.processor.embedding.EmbeddingProvider;
import com.tuandatswe.memora.processor.parsing.DocumentParser;
import com.tuandatswe.memora.processor.parsing.PageContent;
import com.tuandatswe.memora.processor.storage.MinioDownloadService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DocumentIndexingServiceTest {

    @Mock
    private MinioDownloadService minioDownloadService;
    @Mock
    private DocumentParser documentParser;
    @Mock
    private TextChunker textChunker;
    @Mock
    private EmbeddingProvider embeddingProvider;
    @Mock
    private DocumentChunkRepository chunkRepository;
    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    private ObjectMapper objectMapper;
    private SimpleMeterRegistry meterRegistry;
    private DocumentIndexingService service;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        meterRegistry = new SimpleMeterRegistry();
        service = new DocumentIndexingService(
                minioDownloadService,
                documentParser,
                textChunker,
                embeddingProvider,
                chunkRepository,
                kafkaTemplate,
                objectMapper,
                meterRegistry
        );
    }

    @Test
    void shouldThrowNonRetryableWhenPdfIsCorrupted() {
        DocumentUploadedPayload payload = samplePayload();
        byte[] bytes = "corrupt".getBytes();
        when(minioDownloadService.download(payload.storageKey())).thenReturn(bytes);
        when(documentParser.parse(bytes, payload.fileName(), payload.contentType()))
                .thenThrow(new IllegalArgumentException("Failed to parse PDF document: invalid header"));

        assertThatThrownBy(() -> service.process(payload))
                .isInstanceOf(NonRetryableIndexingException.class)
                .hasMessageContaining("Failed to parse PDF");

        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void shouldThrowNonRetryableWhenDocumentHasNoExtractableText() {
        DocumentUploadedPayload payload = samplePayload();
        byte[] bytes = new byte[]{1, 2, 3};
        when(minioDownloadService.download(payload.storageKey())).thenReturn(bytes);
        when(documentParser.parse(bytes, payload.fileName(), payload.contentType())).thenReturn(List.of());
        when(textChunker.chunk(List.of())).thenReturn(List.of());

        assertThatThrownBy(() -> service.process(payload))
                .isInstanceOf(NonRetryableIndexingException.class)
                .hasMessageContaining("No extractable text");

        verify(embeddingProvider, never()).embedDocuments(any());
        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void shouldPropagateTransientEmbeddingFailureForKafkaRetry() {
        DocumentUploadedPayload payload = samplePayload();
        byte[] bytes = "valid".getBytes();
        List<PageContent> pages = List.of(new PageContent(1, "Kafka retry test"));
        List<TextChunk> chunks = List.of(new TextChunk(0, 1, "Kafka retry test"));

        when(minioDownloadService.download(payload.storageKey())).thenReturn(bytes);
        when(documentParser.parse(bytes, payload.fileName(), payload.contentType())).thenReturn(pages);
        when(textChunker.chunk(pages)).thenReturn(chunks);
        when(embeddingProvider.embedDocuments(List.of("Kafka retry test")))
                .thenThrow(new RuntimeException("429 Too Many Requests"));

        assertThatThrownBy(() -> service.process(payload))
                .isInstanceOf(RuntimeException.class)
                .isNotInstanceOf(NonRetryableIndexingException.class)
                .hasMessageContaining("429");

        verify(kafkaTemplate, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void shouldPublishReadyEventWhenIndexingSucceeds() {
        DocumentUploadedPayload payload = samplePayload();
        byte[] bytes = "valid".getBytes();
        List<PageContent> pages = List.of(new PageContent(1, "Hello RAG"));
        List<TextChunk> chunks = List.of(new TextChunk(0, 1, "Hello RAG"));
        List<float[]> vectors = List.of(new float[]{0.1f, 0.2f});

        when(minioDownloadService.download(payload.storageKey())).thenReturn(bytes);
        when(documentParser.parse(bytes, payload.fileName(), payload.contentType())).thenReturn(pages);
        when(textChunker.chunk(pages)).thenReturn(chunks);
        when(embeddingProvider.embedDocuments(List.of("Hello RAG"))).thenReturn(vectors);
        when(embeddingProvider.modelName()).thenReturn("gemini-embedding-001");

        service.process(payload);

        verify(chunkRepository).markDocumentIndexing(payload.documentId());
        verify(chunkRepository).saveAllChunks(
                payload.workspaceId(), payload.documentId(), payload.documentVersion(), chunks, vectors
        );

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq(KafkaTopics.DOCUMENT_PROCESSED), eq(payload.workspaceId().toString()), jsonCaptor.capture());

        EventEnvelope<DocumentProcessedPayload> envelope = objectMapper.readValue(
                jsonCaptor.getValue(),
                new TypeReference<EventEnvelope<DocumentProcessedPayload>>() {}
        );
        assertThat(envelope.payload().status()).isEqualTo(DocumentProcessedPayload.STATUS_READY);
        assertThat(envelope.payload().chunkCount()).isEqualTo(1);
        assertThat(envelope.payload().embeddingModel()).isEqualTo("gemini-embedding-001");
        assertThat(meterRegistry.counter("rag.documents.processed", "status", "READY").count()).isEqualTo(1.0);
        assertThat(meterRegistry.timer("rag.indexing.duration").count()).isEqualTo(1L);
    }

    @Test
    void shouldPublishFailedEventWithTruncatedErrorMessage() {
        DocumentUploadedPayload payload = samplePayload();
        String longError = "E".repeat(600);

        service.publishFailed(payload, longError);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq(KafkaTopics.DOCUMENT_PROCESSED), eq(payload.workspaceId().toString()), jsonCaptor.capture());

        EventEnvelope<DocumentProcessedPayload> envelope = objectMapper.readValue(
                jsonCaptor.getValue(),
                new TypeReference<EventEnvelope<DocumentProcessedPayload>>() {}
        );
        assertThat(envelope.payload().status()).isEqualTo(DocumentProcessedPayload.STATUS_FAILED);
        assertThat(envelope.payload().errorMessage()).hasSize(500);
        assertThat(meterRegistry.counter("rag.documents.processed", "status", "FAILED").count()).isEqualTo(1.0);
    }

    private DocumentUploadedPayload samplePayload() {
        return new DocumentUploadedPayload(
                UUID.randomUUID(),
                UUID.randomUUID(),
                1L,
                "ws/doc/guide.pdf",
                "application/pdf",
                "guide.pdf"
        );
    }
}
