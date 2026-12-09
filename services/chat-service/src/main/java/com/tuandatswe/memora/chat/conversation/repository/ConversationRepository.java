package com.tuandatswe.memora.chat.conversation.repository;

import com.tuandatswe.memora.chat.conversation.entity.Conversation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationRepository extends JpaRepository<Conversation, UUID> {
    List<Conversation> findAllByWorkspaceIdAndOwnerIdOrderByUpdatedAtDesc(UUID workspaceId, UUID ownerId);
    Optional<Conversation> findByIdAndOwnerId(UUID id, UUID ownerId);
}
