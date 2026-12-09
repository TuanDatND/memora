package com.tuandatswe.memora.knowledge.document.messaging;

import com.tuandatswe.memora.events.DocumentProcessedPayload;
import com.tuandatswe.memora.events.EventEnvelope;
import com.tuandatswe.memora.events.KafkaTopics;
import com.tuandatswe.memora.knowledge.document.repository.DocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentProcessedListener {

    private final DocumentRepository documentRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    @KafkaListener(topics = KafkaTopics.DOCUMENT_PROCESSED, groupId = "knowledge-status-group")
    public void onDocumentProcessed(String rawMessage) {
        EventEnvelope<DocumentProcessedPayload> envelope = objectMapper.readValue(
                rawMessage,
                new TypeReference<EventEnvelope<DocumentProcessedPayload>>() {}
        );
        DocumentProcessedPayload payload = envelope.payload();

        documentRepository.findById(payload.documentId()).ifPresentOrElse(document -> {
            if (DocumentProcessedPayload.STATUS_READY.equals(payload.status())) {
                document.markReady(payload.chunkCount(), payload.embeddingModel(), Instant.now());
                log.info("Document {} marked READY ({} chunks)", document.getId(), payload.chunkCount());
            } else {
                document.markFailed(payload.errorMessage(), Instant.now());
                log.warn("Document {} marked FAILED: {}", document.getId(), payload.errorMessage());
            }
            documentRepository.save(document);
        }, () -> log.warn("Received {} for unknown documentId={}", KafkaTopics.DOCUMENT_PROCESSED, payload.documentId()));
    }
}
