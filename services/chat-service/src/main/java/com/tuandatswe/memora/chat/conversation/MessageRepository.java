package com.tuandatswe.memora.chat.conversation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    List<Message> findAllByConversationIdOrderByCreatedAtAsc(UUID conversationId);
    Optional<Message> findByConversationIdAndIdempotencyKey(UUID conversationId, String idempotencyKey);
}
