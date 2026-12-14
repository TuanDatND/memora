package com.tuandatswe.memora.processor.indexing;

import com.tuandatswe.memora.events.DocumentDeletedPayload;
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
public class DocumentDeletedListener {

    private final DocumentDeletionService deletionService;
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
            exclude = {JacksonException.class}
    )
    @KafkaListener(topics = KafkaTopics.DOCUMENT_DELETED, groupId = "indexing-worker-group")
    public void onDocumentDeleted(String rawMessage) {
        EventEnvelope<DocumentDeletedPayload> envelope = objectMapper.readValue(
                rawMessage,
                new TypeReference<EventEnvelope<DocumentDeletedPayload>>() {}
        );
        log.info("Received {} eventId={} documentId={}",
                envelope.eventType(), envelope.eventId(), envelope.payload().documentId());
        deletionService.delete(envelope.payload());
    }

    @DltHandler
    public void onDocumentDeletedDlt(
            String rawMessage,
            @Header(value = KafkaHeaders.RECEIVED_TOPIC, required = false) String topic,
            @Header(value = KafkaHeaders.EXCEPTION_MESSAGE, required = false) String exceptionMessage
    ) {
        log.error("Document deletion moved to DLT topic={} reason={} rawMessage={}",
                topic, exceptionMessage, rawMessage);
    }
}
