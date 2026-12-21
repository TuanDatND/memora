package com.tuandatswe.memora.chat.conversation.service;

import com.tuandatswe.memora.chat.ai.RagPromptBuilder;
import com.tuandatswe.memora.chat.ai.ResilientAiGateway;
import com.tuandatswe.memora.chat.cache.CachedAnswer;
import com.tuandatswe.memora.chat.cache.QaCacheService;
import com.tuandatswe.memora.chat.common.ResourceNotFoundException;
import com.tuandatswe.memora.chat.config.RagProperties;
import com.tuandatswe.memora.chat.conversation.dto.AskQuestionRequest;
import com.tuandatswe.memora.chat.conversation.dto.AskQuestionResponse;
import com.tuandatswe.memora.chat.conversation.dto.Citation;
import com.tuandatswe.memora.chat.conversation.dto.ConversationResponse;
import com.tuandatswe.memora.chat.conversation.dto.CreateConversationRequest;
import com.tuandatswe.memora.chat.conversation.dto.MessageResponse;
import com.tuandatswe.memora.chat.conversation.entity.Conversation;
import com.tuandatswe.memora.chat.conversation.entity.Message;
import com.tuandatswe.memora.chat.conversation.repository.ConversationRepository;
import com.tuandatswe.memora.chat.conversation.repository.MessageRepository;
import com.tuandatswe.memora.chat.retrieval.KnowledgeSearchClient;
import com.tuandatswe.memora.chat.retrieval.RetrievedChunk;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final int SNIPPET_MAX_LEN = 220;

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ResilientAiGateway resilientAiGateway;
    private final KnowledgeSearchClient knowledgeSearchClient;
    private final RagPromptBuilder ragPromptBuilder;
    private final QaCacheService qaCacheService;
    private final RagProperties ragProperties;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    @Transactional
    public ConversationResponse createConversation(
            UUID workspaceId,
            UUID ownerId,
            CreateConversationRequest request
    ) {
        Conversation conversation = new Conversation(
                UUID.randomUUID(),
                workspaceId,
                ownerId,
                request.title().trim(),
                Instant.now()
        );
        return ConversationResponse.from(conversationRepository.save(conversation));
    }

    @Transactional(readOnly = true)
    public List<ConversationResponse> listConversations(UUID workspaceId, UUID ownerId) {
        return conversationRepository.findAllByWorkspaceIdAndOwnerIdOrderByUpdatedAtDesc(workspaceId, ownerId)
                .stream()
                .map(ConversationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MessageResponse> listMessages(UUID conversationId, UUID ownerId) {
        getOwnedConversationOrThrow(conversationId, ownerId);
        return messageRepository.findAllByConversationIdOrderByCreatedAtAsc(conversationId)
                .stream()
                .map(msg -> new MessageResponse(
                        msg.getId(),
                        msg.getRole(),
                        msg.getContent(),
                        parseCitations(msg.getCitationsJson()),
                        msg.getModelUsed(),
                        msg.getLatencyMs(),
                        msg.getCreatedAt()
                ))
                .toList();
    }

    public AskQuestionResponse askQuestion(
            UUID conversationId,
            UUID ownerId,
            String idempotencyKey,
            AskQuestionRequest request
    ) {
        long startNanos = System.nanoTime();
        Conversation conversation = getOwnedConversationOrThrow(conversationId, ownerId);

        String normalizedKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : null;
        if (normalizedKey != null) {
            Optional<Message> existing = messageRepository.findByConversationIdAndIdempotencyKey(
                    conversationId, normalizedKey
            );
            if (existing.isPresent()) {
                Message saved = existing.get();
                return new AskQuestionResponse(
                        saved.getId(),
                        saved.getContent(),
                        parseCitations(saved.getCitationsJson()),
                        saved.getModelUsed(),
                        false,
                        saved.getLatencyMs() != null ? saved.getLatencyMs() : 0
                );
            }
        }

        String question = request.question().trim();
        messageRepository.save(Message.userMessage(conversationId, question, Instant.now()));

        String answer;
        List<Citation> citations;
        String modelUsed;
        boolean cacheHit = false;

        Optional<CachedAnswer> cached = qaCacheService.get(conversation.getWorkspaceId(), question);
        if (cached.isPresent()) {
            recordCacheMetric("hit");
            CachedAnswer hit = cached.get();
            answer = hit.answer();
            citations = hit.citations();
            modelUsed = hit.modelUsed();
            cacheHit = true;
        } else {
            recordCacheMetric("miss");
            List<Double> queryVector = resilientAiGateway.embedQuery(question);
            List<RetrievedChunk> chunks = knowledgeSearchClient.search(
                    conversation.getWorkspaceId(),
                    question,
                    queryVector,
                    ragProperties.topK()
            );

            if (chunks.isEmpty()) {
                answer = "Không tìm thấy tài liệu nào phù hợp trong workspace này để trả lời câu hỏi của bạn.";
                citations = List.of();
                modelUsed = "none";
            } else {
                String userPrompt = ragPromptBuilder.buildUserPrompt(question, chunks);
                ResilientAiGateway.LlmResult llmResult = resilientAiGateway.generateAnswerWithFallback(
                        ragPromptBuilder.systemPrompt(), userPrompt, chunks
                );
                answer = llmResult.answer();
                citations = toCitations(chunks);
                modelUsed = llmResult.modelUsed();

                if (!llmResult.fallbackUsed()) {
                    qaCacheService.put(
                            conversation.getWorkspaceId(),
                            question,
                            new CachedAnswer(answer, citations, modelUsed)
                    );
                }
            }
        }

        int latencyMs = (int) ((System.nanoTime() - startNanos) / 1_000_000L);
        String citationsJson = objectMapper.writeValueAsString(citations);

        Instant now = Instant.now();
        Message assistantMessage = messageRepository.save(Message.assistantMessage(
                conversationId,
                answer,
                citationsJson,
                modelUsed,
                latencyMs,
                normalizedKey,
                now
        ));

        conversation.touch(now);
        conversationRepository.save(conversation);

        return new AskQuestionResponse(
                assistantMessage.getId(),
                answer,
                citations,
                modelUsed,
                cacheHit,
                latencyMs
        );
    }

    public SseEmitter askQuestionStream(
            UUID conversationId,
            UUID ownerId,
            String idempotencyKey,
            AskQuestionRequest request
    ) {
        long startNanos = System.nanoTime();
        // Validate ownership synchronously so missing conversations still return 404
        Conversation conversation = getOwnedConversationOrThrow(conversationId, ownerId);

        String normalizedKey = (idempotencyKey != null && !idempotencyKey.isBlank())
                ? idempotencyKey.trim()
                : null;
        String question = request.question().trim();

        SseEmitter emitter = new SseEmitter(120_000L);
        AtomicBoolean closed = new AtomicBoolean(false);
        emitter.onCompletion(() -> closed.set(true));
        emitter.onTimeout(() -> {
            closed.set(true);
            emitter.complete();
        });
        emitter.onError(ex -> closed.set(true));

        Thread.startVirtualThread(() -> {
            try {
                if (normalizedKey != null) {
                    Optional<Message> existing = messageRepository.findByConversationIdAndIdempotencyKey(
                            conversationId, normalizedKey
                    );
                    if (existing.isPresent()) {
                        Message saved = existing.get();
                        List<Citation> existingCitations = parseCitations(saved.getCitationsJson());
                        sendSseEvent(emitter, closed, "citations", existingCitations);
                        sendSseEvent(emitter, closed, "delta", Map.of("content", saved.getContent()));
                        sendSseEvent(emitter, closed, "done", new AskQuestionResponse(
                                saved.getId(),
                                saved.getContent(),
                                existingCitations,
                                saved.getModelUsed(),
                                false,
                                saved.getLatencyMs() != null ? saved.getLatencyMs() : 0
                        ));
                        safeComplete(emitter, closed);
                        return;
                    }
                }

                messageRepository.save(Message.userMessage(conversationId, question, Instant.now()));

                String answer;
                List<Citation> citations;
                String modelUsed;
                boolean cacheHit = false;

                Optional<CachedAnswer> cached = qaCacheService.get(conversation.getWorkspaceId(), question);
                if (cached.isPresent()) {
                    recordCacheMetric("hit");
                    CachedAnswer hit = cached.get();
                    answer = hit.answer();
                    citations = hit.citations();
                    modelUsed = hit.modelUsed();
                    cacheHit = true;
                    sendSseEvent(emitter, closed, "citations", citations);
                    sendSseEvent(emitter, closed, "delta", Map.of("content", answer));
                } else {
                    recordCacheMetric("miss");
                    List<Double> queryVector = resilientAiGateway.embedQuery(question);
                    List<RetrievedChunk> chunks = knowledgeSearchClient.search(
                            conversation.getWorkspaceId(),
                            question,
                            queryVector,
                            ragProperties.topK()
                    );

                    if (chunks.isEmpty()) {
                        answer = "Không tìm thấy tài liệu nào phù hợp trong workspace này để trả lời câu hỏi của bạn.";
                        citations = List.of();
                        modelUsed = "none";
                        sendSseEvent(emitter, closed, "citations", citations);
                        sendSseEvent(emitter, closed, "delta", Map.of("content", answer));
                    } else {
                        citations = toCitations(chunks);
                        sendSseEvent(emitter, closed, "citations", citations);

                        String userPrompt = ragPromptBuilder.buildUserPrompt(question, chunks);
                        ResilientAiGateway.LlmResult llmResult = resilientAiGateway.streamAnswerWithFallback(
                                ragPromptBuilder.systemPrompt(),
                                userPrompt,
                                chunks,
                                delta -> sendSseEvent(emitter, closed, "delta", Map.of("content", delta))
                        );
                        answer = llmResult.answer();
                        modelUsed = llmResult.modelUsed();

                        if (!llmResult.fallbackUsed()) {
                            qaCacheService.put(
                                    conversation.getWorkspaceId(),
                                    question,
                                    new CachedAnswer(answer, citations, modelUsed)
                            );
                        }
                    }
                }

                int latencyMs = (int) ((System.nanoTime() - startNanos) / 1_000_000L);
                String citationsJson = objectMapper.writeValueAsString(citations);

                Instant now = Instant.now();
                Message assistantMessage = messageRepository.save(Message.assistantMessage(
                        conversationId,
                        answer,
                        citationsJson,
                        modelUsed,
                        latencyMs,
                        normalizedKey,
                        now
                ));

                conversation.touch(now);
                conversationRepository.save(conversation);

                sendSseEvent(emitter, closed, "done", new AskQuestionResponse(
                        assistantMessage.getId(),
                        answer,
                        citations,
                        modelUsed,
                        cacheHit,
                        latencyMs
                ));
                safeComplete(emitter, closed);
            } catch (Exception ex) {
                log.error("SSE streaming failed for conversation {}", conversationId, ex);
                sendSseEvent(emitter, closed, "error", Map.of(
                        "message", ex.getMessage() != null ? ex.getMessage() : "Streaming error"
                ));
                safeComplete(emitter, closed);
            }
        });

        return emitter;
    }

    private void sendSseEvent(SseEmitter emitter, AtomicBoolean closed, String eventName, Object data) {
        if (closed.get()) {
            return;
        }
        try {
            emitter.send(SseEmitter.event()
                    .name(eventName)
                    .data(objectMapper.writeValueAsString(data), MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            closed.set(true);
            log.debug("Client disconnected during SSE event '{}': {}", eventName, ex.getMessage());
        }
    }

    private void safeComplete(SseEmitter emitter, AtomicBoolean closed) {
        if (closed.compareAndSet(false, true)) {
            emitter.complete();
        }
    }

    private Conversation getOwnedConversationOrThrow(UUID conversationId, UUID ownerId) {
        return conversationRepository.findByIdAndOwnerId(conversationId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found: " + conversationId));
    }

    private List<Citation> toCitations(List<RetrievedChunk> chunks) {
        List<Citation> citations = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk chunk = chunks.get(i);
            String fullContent = chunk.content() != null ? chunk.content().trim() : "";
            citations.add(new Citation(
                    i + 1,
                    chunk.documentId(),
                    chunk.fileName(),
                    chunk.pageNumber(),
                    truncateSnippet(fullContent),
                    fullContent
            ));
        }
        return citations;
    }

    private String truncateSnippet(String content) {
        if (content == null) {
            return "";
        }
        String singleLine = content.replaceAll("\\s+", " ").trim();
        if (singleLine.length() <= SNIPPET_MAX_LEN) {
            return singleLine;
        }
        return singleLine.substring(0, SNIPPET_MAX_LEN) + "...";
    }

    private List<Citation> parseCitations(String citationsJson) {
        if (citationsJson == null || citationsJson.isBlank()) {
            return List.of();
        }
        return objectMapper.readValue(citationsJson, new TypeReference<List<Citation>>() {});
    }

    private void recordCacheMetric(String result) {
        Counter.builder("rag.qa.cache.requests")
                .description("Total Q&A cache lookups by hit/miss")
                .tag("result", result)
                .register(meterRegistry)
                .increment();
    }
}
