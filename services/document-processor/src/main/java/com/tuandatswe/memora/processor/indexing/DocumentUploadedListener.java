package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.events.DocumentUploadedPayload;
import com.tuandatswe.memora.events.EventEnvelope;
import com.tuandatswe.memora.events.KafkaTopics;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.BackOff;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@RequiredArgsConstructor
public class DocumentUploadedListener {

    private final DocumentIndexingService indexingService;
    private final ObjectMapper objectMapper;

    @RetryableTopic(
            attempts = "${memora.kafka.retry.attempts:4}",
            backOff = @BackOff(
                    delayString = "${memora.kafka.retry.initial-delay-ms:2000}",
                    multiplierString = "${memora.kafka.retry.multiplier:4.0}",
                    maxDelayString = "${memora.kafka.retry.max-delay-ms:30000}"
            ),
            dltTopicSuffix = ".dlt",
            dltStrategy = DltStrategy.FAIL_ON_ERROR,
            autoCreateTopics = "true",
            exclude = {NonRetryableIndexingException.class, JacksonException.class}
    )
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

    @DltHandler
    public void onDocumentUploadedDlt(
            String rawMessage,
            @Header(value = KafkaHeaders.RECEIVED_TOPIC, required = false) String topic,
            @Header(value = KafkaHeaders.EXCEPTION_MESSAGE, required = false) String exceptionMessage
    ) {
        log.error("Document indexing moved to DLT topic={} reason={}", topic, exceptionMessage);
        try {
            EventEnvelope<DocumentUploadedPayload> envelope = objectMapper.readValue(
                    rawMessage,
                    new TypeReference<EventEnvelope<DocumentUploadedPayload>>() {}
            );
            if (envelope != null && envelope.payload() != null) {
                indexingService.publishFailed(envelope.payload(), exceptionMessage);
            }
        } catch (Exception ex) {
            log.error("Unable to deserialize DLT payload on topic={}, raw message logged for manual inspection", topic, ex);
        }
    }
}
