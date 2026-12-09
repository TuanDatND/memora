package com.tuandatswe.memora.chat.conversation;

import com.tuandatswe.memora.chat.ai.LlmProvider;
import com.tuandatswe.memora.chat.ai.QueryEmbeddingProvider;
import com.tuandatswe.memora.chat.ai.RagPromptBuilder;
import com.tuandatswe.memora.chat.common.ResourceNotFoundException;
import com.tuandatswe.memora.chat.config.ChatProperties;
import com.tuandatswe.memora.chat.retrieval.KnowledgeSearchClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ChatService {

    private static final int SNIPPET_MAX_LEN = 220;

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final QueryEmbeddingProvider embeddingProvider;
    private final KnowledgeSearchClient knowledgeSearchClient;
    private final RagPromptBuilder ragPromptBuilder;
    private final LlmProvider llmProvider;
    private final ChatProperties.RagProperties ragProperties;
    private final ObjectMapper objectMapper;

    @Transactional
    public ChatDtos.ConversationResponse createConversation(
            UUID workspaceId,
            UUID ownerId,
            ChatDtos.CreateConversationRequest request
    ) {
        Conversation conversation = new Conversation(
                UUID.randomUUID(),
                workspaceId,
                ownerId,
                request.title().trim(),
                Instant.now()
        );
        return ChatDtos.ConversationResponse.from(conversationRepository.save(conversation));
    }

    @Transactional(readOnly = true)
    public List<ChatDtos.ConversationResponse> listConversations(UUID workspaceId, UUID ownerId) {
        return conversationRepository.findAllByWorkspaceIdAndOwnerIdOrderByUpdatedAtDesc(workspaceId, ownerId)
                .stream()
                .map(ChatDtos.ConversationResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChatDtos.MessageResponse> listMessages(UUID conversationId, UUID ownerId) {
        getOwnedConversationOrThrow(conversationId, ownerId);
        return messageRepository.findAllByConversationIdOrderByCreatedAtAsc(conversationId)
                .stream()
                .map(msg -> new ChatDtos.MessageResponse(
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

    public ChatDtos.AskQuestionResponse askQuestion(
            UUID conversationId,
            UUID ownerId,
            String idempotencyKey,
            ChatDtos.AskQuestionRequest request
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
                return new ChatDtos.AskQuestionResponse(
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

        List<Double> queryVector = embeddingProvider.embedQuery(question);
        List<KnowledgeSearchClient.RetrievedChunk> chunks = knowledgeSearchClient.search(
                conversation.getWorkspaceId(),
                question,
                queryVector,
                ragProperties.topK()
        );

        String answer;
        List<ChatDtos.Citation> citations;
        String modelUsed;

        if (chunks.isEmpty()) {
            answer = "Không tìm thấy tài liệu nào phù hợp trong workspace này để trả lời câu hỏi của bạn.";
            citations = List.of();
            modelUsed = "none";
        } else {
            String userPrompt = ragPromptBuilder.buildUserPrompt(question, chunks);
            answer = llmProvider.generateAnswer(ragPromptBuilder.systemPrompt(), userPrompt);
            citations = toCitations(chunks);
            modelUsed = llmProvider.modelName();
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

        return new ChatDtos.AskQuestionResponse(
                assistantMessage.getId(),
                answer,
                citations,
                modelUsed,
                false,
                latencyMs
        );
    }

    private Conversation getOwnedConversationOrThrow(UUID conversationId, UUID ownerId) {
        return conversationRepository.findByIdAndOwnerId(conversationId, ownerId)
                .orElseThrow(() -> new ResourceNotFoundException("Conversation not found: " + conversationId));
    }

    private List<ChatDtos.Citation> toCitations(List<KnowledgeSearchClient.RetrievedChunk> chunks) {
        List<ChatDtos.Citation> citations = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            KnowledgeSearchClient.RetrievedChunk chunk = chunks.get(i);
            citations.add(new ChatDtos.Citation(
                    i + 1,
                    chunk.documentId(),
                    chunk.fileName(),
                    chunk.pageNumber(),
                    truncateSnippet(chunk.content())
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

    private List<ChatDtos.Citation> parseCitations(String citationsJson) {
        if (citationsJson == null || citationsJson.isBlank()) {
            return List.of();
        }
        return objectMapper.readValue(citationsJson, new TypeReference<List<ChatDtos.Citation>>() {});
    }
}
