package com.tuandatswe.memora.knowledge.outbox.service;

import com.tuandatswe.memora.events.EventEnvelope;
import com.tuandatswe.memora.knowledge.outbox.entity.OutboxEvent;
import com.tuandatswe.memora.knowledge.outbox.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public <T> OutboxEvent enqueue(
            String aggregateType,
            UUID aggregateId,
            String topic,
            String partitionKey,
            String eventType,
            T payload
    ) {
        EventEnvelope<T> envelope = EventEnvelope.of(eventType, payload);
        String payloadJson = objectMapper.writeValueAsString(envelope);

        OutboxEvent event = new OutboxEvent(
                envelope.eventId(),
                aggregateType,
                aggregateId,
                topic,
                partitionKey,
                eventType,
                payloadJson,
                envelope.occurredAt()
        );
        return outboxEventRepository.save(event);
    }
}
