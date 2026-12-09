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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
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
}
