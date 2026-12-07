package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.events.DocumentUploadedPayload;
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
public class DocumentUploadedListener {

    private final DocumentIndexingService indexingService;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = KafkaTopics.DOCUMENT_UPLOADED, groupId = "indexing-worker-group")
    public void onDocumentUploaded(String rawMessage) {
        EventEnvelope<DocumentUploadedPayload> envelope = objectMapper.readValue(
                rawMessage,
                new TypeReference<EventEnvelope<DocumentUploadedPayload>>() {}
        );
        log.info("Received {} eventId={} documentId={}",
                envelope.eventType(), envelope.eventId(), envelope.payload().documentId());
        indexingService.process(envelope.payload());
    }
}
