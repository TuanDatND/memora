package com.tuandatswe.memora.chat.conversation;

import com.tuandatswe.memora.chat.conversation.entity.Conversation;
import com.tuandatswe.memora.chat.conversation.entity.Message;
import com.tuandatswe.memora.chat.conversation.entity.MessageRole;
import com.tuandatswe.memora.chat.conversation.repository.ConversationRepository;
import com.tuandatswe.memora.chat.conversation.repository.MessageRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false"
})
@Testcontainers
class ChatPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private MessageRepository messageRepository;

    @Test
    void shouldIsolateConversationsByOwnerAndOrderMessagesChronologically() {
        UUID workspaceId = UUID.randomUUID();
        UUID ownerA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();
        Instant t0 = Instant.now();

        Conversation conv = conversationRepository.save(
                new Conversation(UUID.randomUUID(), workspaceId, ownerA, "Kafka Q&A", t0)
        );

        assertThat(conversationRepository.findByIdAndOwnerId(conv.getId(), ownerA)).isPresent();
        assertThat(conversationRepository.findByIdAndOwnerId(conv.getId(), ownerB)).isEmpty();

        messageRepository.save(Message.userMessage(conv.getId(), "What is KRaft?", t0.plusSeconds(1)));
        messageRepository.save(Message.assistantMessage(
                conv.getId(),
                "KRaft removes Zookeeper [1].",
                "[{\"index\":1,\"fileName\":\"kafka.pdf\",\"pageNumber\":2}]",
                "gemini-2.5-flash",
                320,
                "idem-key-1",
                t0.plusSeconds(2)
        ));

        List<Message> history = messageRepository.findAllByConversationIdOrderByCreatedAtAsc(conv.getId());
        assertThat(history).hasSize(2);
        assertThat(history.get(0).getRole()).isEqualTo(MessageRole.USER);
        assertThat(history.get(1).getRole()).isEqualTo(MessageRole.ASSISTANT);
        assertThat(history.get(1).getCitationsJson()).contains("kafka.pdf");
    }

    @Test
    void shouldEnforceIdempotencyKeyUniquenessWhileAllowingMultipleNullKeys() {
        UUID convId = UUID.randomUUID();
        Instant now = Instant.now();
        conversationRepository.save(new Conversation(convId, UUID.randomUUID(), UUID.randomUUID(), "Idem Test", now));

        // Multiple NULL idempotency keys must be allowed (partial unique index)
        messageRepository.saveAndFlush(Message.userMessage(convId, "Question 1", now));
        messageRepository.saveAndFlush(Message.userMessage(convId, "Question 2", now.plusSeconds(1)));

        // First message with idempotency key succeeds
        messageRepository.saveAndFlush(Message.assistantMessage(
                convId, "Answer 1", "[]", "gemini-2.5-flash", 100, "dup-key", now.plusSeconds(2)
        ));

        // Duplicate (conversation_id, idempotency_key) must be rejected by PostgreSQL
        assertThatThrownBy(() -> messageRepository.saveAndFlush(Message.assistantMessage(
                convId, "Answer 1 duplicate", "[]", "gemini-2.5-flash", 100, "dup-key", now.plusSeconds(3)
        ))).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldAllowOnlyOneMessageUnderConcurrentDuplicateIdempotencyKeys() throws Exception {
        UUID convId = UUID.randomUUID();
        Instant now = Instant.now();
        conversationRepository.saveAndFlush(
                new Conversation(convId, UUID.randomUUID(), UUID.randomUUID(), "Concurrent Idem Test", now)
        );

        int threadCount = 20;
        String sharedKey = "concurrent-idem-key";
        CountDownLatch ready = new CountDownLatch(threadCount);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();

        try (ExecutorService pool = Executors.newFixedThreadPool(threadCount)) {
            List<Future<?>> futures = new ArrayList<>(threadCount);
            for (int t = 0; t < threadCount; t++) {
                int idx = t;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    try {
                        messageRepository.saveAndFlush(Message.assistantMessage(
                                convId, "Answer #" + idx, "[]", "gemini-2.5-flash", 100, sharedKey, now.plusMillis(idx)
                        ));
                        succeeded.incrementAndGet();
                    } catch (DataIntegrityViolationException ex) {
                        rejected.incrementAndGet();
                    }
                    return null;
                }));
            }

            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            for (Future<?> f : futures) {
                f.get(20, TimeUnit.SECONDS);
            }
        }

        // Partial unique index must guarantee exactly 1 insert succeeds and 19 duplicates are rejected
        assertThat(succeeded.get()).isEqualTo(1);
        assertThat(rejected.get()).isEqualTo(threadCount - 1);
        assertThat(messageRepository.findAllByConversationIdOrderByCreatedAtAsc(convId)).hasSize(1);
    }
}
