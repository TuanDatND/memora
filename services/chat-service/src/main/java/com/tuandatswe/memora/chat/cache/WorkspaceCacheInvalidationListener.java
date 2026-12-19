package com.tuandatswe.memora.chat.cache;

import com.tuandatswe.memora.events.DocumentDeletedPayload;
import com.tuandatswe.memora.events.DocumentProcessedPayload;
import com.tuandatswe.memora.events.EventEnvelope;
import com.tuandatswe.memora.events.KafkaTopics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class WorkspaceCacheInvalidationListener {

    private final ProcessedEventRepository processedEventRepository;
    private final QaCacheService qaCacheService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = KafkaTopics.DOCUMENT_PROCESSED, groupId = "chat-cache-group")
    public void onDocumentProcessed(String rawMessage) {
        EventEnvelope<DocumentProcessedPayload> envelope = objectMapper.readValue(
                rawMessage,
                new TypeReference<EventEnvelope<DocumentProcessedPayload>>() {}
        );
        DocumentProcessedPayload payload = envelope.payload();
        if (!DocumentProcessedPayload.STATUS_READY.equals(payload.status())) {
            return;
        }
        if (!processedEventRepository.tryMarkProcessed(envelope.eventId())) {
            log.debug("Skipping duplicate {} eventId={}", KafkaTopics.DOCUMENT_PROCESSED, envelope.eventId());
            return;
        }
        qaCacheService.invalidateWorkspace(payload.workspaceId());
    }

    @KafkaListener(topics = KafkaTopics.DOCUMENT_DELETED, groupId = "chat-cache-group")
    public void onDocumentDeleted(String rawMessage) {
        EventEnvelope<DocumentDeletedPayload> envelope = objectMapper.readValue(
                rawMessage,
                new TypeReference<EventEnvelope<DocumentDeletedPayload>>() {}
        );
        if (!processedEventRepository.tryMarkProcessed(envelope.eventId())) {
            log.debug("Skipping duplicate {} eventId={}", KafkaTopics.DOCUMENT_DELETED, envelope.eventId());
            return;
        }
        qaCacheService.invalidateWorkspace(envelope.payload().workspaceId());
    }
}
