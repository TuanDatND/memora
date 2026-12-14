package com.tuandatswe.memora.knowledge.document.messaging;

import com.tuandatswe.memora.events.DocumentDeletedPayload;
import com.tuandatswe.memora.events.DocumentUploadedPayload;
import com.tuandatswe.memora.events.KafkaTopics;
import com.tuandatswe.memora.knowledge.document.entity.Document;
import com.tuandatswe.memora.knowledge.outbox.service.OutboxService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentEventPublisher {

    private static final String AGGREGATE_TYPE_DOCUMENT = "DOCUMENT";

    private final OutboxService outboxService;

    public void publishDocumentUploaded(Document document) {
        DocumentUploadedPayload payload = new DocumentUploadedPayload(
                document.getId(),
                document.getWorkspaceId(),
                document.getVersion(),
                document.getStorageKey(),
                document.getContentType(),
                document.getFileName()
        );

        var event = outboxService.enqueue(
                AGGREGATE_TYPE_DOCUMENT,
                document.getId(),
                KafkaTopics.DOCUMENT_UPLOADED,
                document.getId().toString(),
                DocumentUploadedPayload.EVENT_TYPE,
                payload
        );

        log.info("Enqueued outbox eventId={} topic={} for documentId={}",
                event.getId(), KafkaTopics.DOCUMENT_UPLOADED, document.getId());
    }

    public void publishDocumentDeleted(Document document) {
        DocumentDeletedPayload payload = new DocumentDeletedPayload(
                document.getId(),
                document.getWorkspaceId(),
                document.getStorageKey()
        );

        var event = outboxService.enqueue(
                AGGREGATE_TYPE_DOCUMENT,
                document.getId(),
                KafkaTopics.DOCUMENT_DELETED,
                document.getId().toString(),
                DocumentDeletedPayload.EVENT_TYPE,
                payload
        );

        log.info("Enqueued outbox eventId={} topic={} for documentId={}",
                event.getId(), KafkaTopics.DOCUMENT_DELETED, document.getId());
    }
}
