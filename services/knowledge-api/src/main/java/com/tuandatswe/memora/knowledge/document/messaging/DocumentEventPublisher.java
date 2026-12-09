package com.tuandatswe.memora.knowledge.document.messaging;

import com.tuandatswe.memora.events.DocumentUploadedPayload;
import com.tuandatswe.memora.events.EventEnvelope;
import com.tuandatswe.memora.events.KafkaTopics;
import com.tuandatswe.memora.knowledge.document.entity.Document;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentEventPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;

    public void publishDocumentUploaded(Document document) {
        DocumentUploadedPayload payload = new DocumentUploadedPayload(
                document.getId(),
                document.getWorkspaceId(),
                document.getVersion(),
                document.getStorageKey(),
                document.getContentType(),
                document.getFileName()
        );
        EventEnvelope<DocumentUploadedPayload> envelope =
                EventEnvelope.of(DocumentUploadedPayload.EVENT_TYPE, payload);

        String messageJson = objectMapper.writeValueAsString(envelope);
        String partitionKey = document.getId().toString();

        kafkaTemplate.send(KafkaTopics.DOCUMENT_UPLOADED, partitionKey, messageJson)
                .whenComplete((result, ex) -> {
                    if (ex != null) {
                        log.error("Failed to publish {} for documentId={}", KafkaTopics.DOCUMENT_UPLOADED, document.getId(), ex);
                    } else {
                        log.info("Published {} for documentId={} to partition={} offset={}",
                                KafkaTopics.DOCUMENT_UPLOADED,
                                document.getId(),
                                result.getRecordMetadata().partition(),
                                result.getRecordMetadata().offset());
                    }
                });
    }
}
