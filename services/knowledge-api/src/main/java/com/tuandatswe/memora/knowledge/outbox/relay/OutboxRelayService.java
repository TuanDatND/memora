package com.tuandatswe.memora.knowledge.outbox.relay;

import com.tuandatswe.memora.knowledge.config.OutboxProperties;
import com.tuandatswe.memora.knowledge.outbox.entity.OutboxEvent;
import com.tuandatswe.memora.knowledge.outbox.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxRelayService {

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final OutboxProperties properties;

    @Transactional
    public int relayBatch() {
        List<OutboxEvent> pendingEvents = outboxEventRepository.findPendingBatchForUpdate(properties.batchSize());
        if (pendingEvents.isEmpty()) {
            return 0;
        }

        int publishedCount = 0;
        for (OutboxEvent event : pendingEvents) {
            try {
                var result = kafkaTemplate.send(event.getTopic(), event.getPartitionKey(), event.getPayload())
                        .get(properties.sendTimeoutSeconds(), TimeUnit.SECONDS);

                event.markPublished(Instant.now());
                publishedCount++;
                log.info("Relayed outbox eventId={} topic={} partition={} offset={}",
                        event.getId(),
                        event.getTopic(),
                        result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                event.recordFailure("Interrupted while publishing to Kafka", properties.maxRetries());
                log.warn("Interrupted while relaying outbox eventId={}", event.getId(), ex);
                break;
            } catch (Exception ex) {
                event.recordFailure(ex.getMessage(), properties.maxRetries());
                log.error("Failed to relay outbox eventId={} (retry {}/{})",
                        event.getId(), event.getRetryCount(), properties.maxRetries(), ex);
            }
        }

        outboxEventRepository.saveAll(pendingEvents);
        return publishedCount;
    }
}
