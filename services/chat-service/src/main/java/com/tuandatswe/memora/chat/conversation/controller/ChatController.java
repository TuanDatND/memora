package com.tuandatswe.memora.chat.conversation.controller;

import com.tuandatswe.memora.chat.conversation.dto.AskQuestionRequest;
import com.tuandatswe.memora.chat.conversation.dto.AskQuestionResponse;
import com.tuandatswe.memora.chat.conversation.dto.ConversationResponse;
import com.tuandatswe.memora.chat.conversation.dto.CreateConversationRequest;
import com.tuandatswe.memora.chat.conversation.dto.MessageResponse;
import com.tuandatswe.memora.chat.conversation.service.ChatService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class ChatController {

    private static final UUID DEFAULT_DEV_OWNER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    private final ChatService chatService;

    @PostMapping("/api/v1/workspaces/{workspaceId}/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    public ConversationResponse createConversation(
            @PathVariable UUID workspaceId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId,
            @Valid @RequestBody CreateConversationRequest request
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : DEFAULT_DEV_OWNER_ID;
        return chatService.createConversation(workspaceId, resolvedOwner, request);
    }

    @GetMapping("/api/v1/workspaces/{workspaceId}/conversations")
    public List<ConversationResponse> listConversations(
            @PathVariable UUID workspaceId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : DEFAULT_DEV_OWNER_ID;
        return chatService.listConversations(workspaceId, resolvedOwner);
    }

    @PostMapping("/api/v1/conversations/{conversationId}/messages")
    public AskQuestionResponse askQuestion(
            @PathVariable UUID conversationId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody AskQuestionRequest request
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : DEFAULT_DEV_OWNER_ID;
        return chatService.askQuestion(conversationId, resolvedOwner, idempotencyKey, request);
    }

    @PostMapping(
            value = "/api/v1/conversations/{conversationId}/messages/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE
    )
    public SseEmitter askQuestionStream(
            @PathVariable UUID conversationId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId,
            @RequestHeader(value = "X-Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody AskQuestionRequest request
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : DEFAULT_DEV_OWNER_ID;
        return chatService.askQuestionStream(conversationId, resolvedOwner, idempotencyKey, request);
    }

    @GetMapping("/api/v1/conversations/{conversationId}/messages")
    public List<MessageResponse> listMessages(
            @PathVariable UUID conversationId,
            @RequestHeader(value = "X-Owner-Id", required = false) UUID ownerId
    ) {
        UUID resolvedOwner = ownerId != null ? ownerId : DEFAULT_DEV_OWNER_ID;
        return chatService.listMessages(conversationId, resolvedOwner);
    }
}
