package com.tuandatswe.memora.knowledge.outbox.relay;

import com.tuandatswe.memora.knowledge.config.OutboxProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class OutboxRelayWorker {

    private final OutboxRelayService outboxRelayService;
    private final OutboxProperties properties;

    @Scheduled(fixedDelayString = "${memora.outbox.poll-interval-ms:1000}")
    public void pollAndRelay() {
        if (!properties.relayEnabled()) {
            return;
        }
        outboxRelayService.relayBatch();
    }
}
