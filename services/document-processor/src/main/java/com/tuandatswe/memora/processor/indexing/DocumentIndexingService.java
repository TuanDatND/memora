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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIndexingService {

    private final MinioDownloadService minioDownloadService;
    private final DocumentParser documentParser;
    private final TextChunker textChunker;
    private final EmbeddingProvider embeddingProvider;
    private final DocumentChunkRepository chunkRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public void process(DocumentUploadedPayload payload) {
        log.info("Start indexing documentId={} fileName={}", payload.documentId(), payload.fileName());
        try {
            chunkRepository.markDocumentIndexing(payload.documentId());

            byte[] fileBytes = minioDownloadService.download(payload.storageKey());
            List<PageContent> pages = documentParser.parse(fileBytes, payload.fileName(), payload.contentType());
            List<TextChunk> chunks = textChunker.chunk(pages);

            if (chunks.isEmpty()) {
                publishProcessed(DocumentProcessedPayload.failed(
                        payload.documentId(),
                        payload.workspaceId(),
                        payload.documentVersion(),
                        "No extractable text found in document"
                ));
                return;
            }

            List<String> texts = chunks.stream().map(TextChunk::content).toList();
            List<float[]> vectors = embeddingProvider.embedDocuments(texts);

            chunkRepository.saveAllChunks(
                    payload.workspaceId(),
                    payload.documentId(),
                    payload.documentVersion(),
                    chunks,
                    vectors
            );

            publishProcessed(DocumentProcessedPayload.ready(
                    payload.documentId(),
                    payload.workspaceId(),
                    payload.documentVersion(),
                    chunks.size(),
                    embeddingProvider.modelName()
            ));
            log.info("Finished indexing documentId={} ({} chunks)", payload.documentId(), chunks.size());
        } catch (Exception ex) {
            log.error("Failed indexing documentId={}", payload.documentId(), ex);
            publishProcessed(DocumentProcessedPayload.failed(
                    payload.documentId(),
                    payload.workspaceId(),
                    payload.documentVersion(),
                    truncateError(ex.getMessage())
            ));
        }
    }

    private void publishProcessed(DocumentProcessedPayload payload) {
        EventEnvelope<DocumentProcessedPayload> envelope =
                EventEnvelope.of(DocumentProcessedPayload.EVENT_TYPE, payload);
        String json = objectMapper.writeValueAsString(envelope);
        String partitionKey = payload.workspaceId().toString();
        kafkaTemplate.send(KafkaTopics.DOCUMENT_PROCESSED, partitionKey, json);
    }

    private String truncateError(String message) {
        if (message == null || message.isBlank()) {
            return "Unknown indexing error";
        }
        return message.length() > 500 ? message.substring(0, 500) : message;
    }
}
