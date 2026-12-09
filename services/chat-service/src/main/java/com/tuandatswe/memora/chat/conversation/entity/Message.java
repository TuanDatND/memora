package com.tuandatswe.memora.chat.conversation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnTransformer;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "messages")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Message {

    @Id
    private UUID id;

    @Column(name = "conversation_id", nullable = false)
    private UUID conversationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private MessageRole role;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "citations", columnDefinition = "jsonb")
    @ColumnTransformer(write = "?::jsonb")
    private String citationsJson;

    @Column(name = "model_used", length = 100)
    private String modelUsed;

    @Column(name = "latency_ms")
    private Integer latencyMs;

    @Column(name = "idempotency_key", length = 100)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public static Message userMessage(UUID conversationId, String content, Instant now) {
        Message msg = new Message();
        msg.id = UUID.randomUUID();
        msg.conversationId = conversationId;
        msg.role = MessageRole.USER;
        msg.content = content;
        msg.createdAt = now;
        return msg;
    }

    public static Message assistantMessage(
            UUID conversationId,
            String content,
            String citationsJson,
            String modelUsed,
            int latencyMs,
            String idempotencyKey,
            Instant now
    ) {
        Message msg = new Message();
        msg.id = UUID.randomUUID();
        msg.conversationId = conversationId;
        msg.role = MessageRole.ASSISTANT;
        msg.content = content;
        msg.citationsJson = citationsJson;
        msg.modelUsed = modelUsed;
        msg.latencyMs = latencyMs;
        msg.idempotencyKey = idempotencyKey;
        msg.createdAt = now;
        return msg;
    }
}
