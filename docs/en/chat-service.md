> **Language:** [English](../en/chat-service.md) | [Tiếng Việt](../vi/chat-service.md)

# Chat Service (`services/chat-service`)

> **Summary:** RAG Q&A microservice managing per-workspace conversations, grounded LLM answer generation with inline citations, and persistent message history in an isolated `Chat DB`.  
> **Scope:** `services/chat-service` (`com.tuandatswe.memora.chat`, port `8082`) · **Phase:** `Phase 1–3`

---

## 1. Overview & Design Principles
- **Problem Solved:** Lets users ask natural-language questions scoped to a specific workspace, retrieves the top-K relevant document snippets via `knowledge-api`, generates grounded answers citing exact files and page numbers, and persists conversation history.
- **Data Ownership & Boundaries:**
  - **Owns:** `Chat DB` (`PostgreSQL 16`, port `5433`, Flyway migration `V1__init_chat_schema.sql`) storing `conversations` and `messages` (including `citations` as `JSONB`).
  - **Does NOT own:** `Knowledge DB` or MinIO. Stores only `workspace_id UUID` without cross-database foreign keys.
- **Architectural Rules:**
  - **Strict Service Isolation:** Never queries `Knowledge DB` directly and never calls `document-processor`. All retrieval goes synchronously via `RestClient` to `knowledge-api`'s `/internal/v1/workspaces/{workspaceId}/search`.
  - **Asymmetric Embedding Alignment:** Embeds user queries with the exact same model (`gemini-embedding-001`) and dimensionality (`768`) as `document-processor`, using `taskType = RETRIEVAL_QUERY`.
  - **Dedicated HTTP Timeouts & Non-Transactional External I/O:** Uses separate cloned `RestClient` beans (`knowledgeRestClient`: 3s connect / 5s read; `geminiRestClient`: 5s connect / 30s read). `ChatService.askQuestion()` is intentionally **not** `@Transactional` so DB connections are never held during Gemini/HTTP latency.

---

## 2. Architecture & Flow

```mermaid
sequenceDiagram
    actor Client
    participant Chat as chat-service (:8082)
    participant ChatDB as Chat DB (:5433)
    participant Gemini as Gemini API
    participant KAPI as knowledge-api (:8081)

    Client->>Chat: POST /api/v1/conversations/{convId}/messages (X-Idempotency-Key?)
    Chat->>ChatDB: Verify conversation ownership & check idempotency key
    Chat->>ChatDB: Save USER message
    Chat->>Gemini: embedContent (RETRIEVAL_QUERY, 768d)
    Gemini-->>Chat: queryEmbedding
    Chat->>KAPI: POST /internal/v1/workspaces/{wsId}/search (topK=5)
    KAPI-->>Chat: Top-K RetrievedChunks (fileName, pageNumber, content)
    alt Chunks found
        Chat->>Gemini: generateContent (grounded system prompt + numbered context)
        Gemini-->>Chat: Answer with inline citations [1], [2]
    else No chunks
        Chat->>Chat: Return grounded fallback (skip LLM call)
    end
    Chat->>ChatDB: Save ASSISTANT message (citations JSONB, modelUsed, latencyMs)
    Chat-->>Client: 200 OK (AskQuestionResponse)
```

---

## 3. Core Components & Contracts

### 3.1. REST API Endpoints

| Method | Path | Status | Controller | Description |
|---|---|---|---|---|
| `POST` | `/api/v1/workspaces/{workspaceId}/conversations` | `201` | `ChatController` | Create a new conversation scoped to `workspaceId` and `X-Owner-Id`. |
| `GET` | `/api/v1/workspaces/{workspaceId}/conversations` | `200` | `ChatController` | List user conversations in a workspace, ordered by `updated_at DESC`. |
| `POST` | `/api/v1/conversations/{conversationId}/messages` | `200` | `ChatController` | Ask a RAG question (supports optional `X-Idempotency-Key` header to prevent duplicate LLM calls). |
| `GET` | `/api/v1/conversations/{conversationId}/messages` | `200` | `ChatController` | Retrieve full message history and citations ordered chronologically. |

### 3.2. Database Schema (`V1__init_chat_schema.sql`, `V2__add_processed_events.sql`) & Redis Keys

| Store / Table | Key Columns / Pattern | Indexes / TTL |
|---|---|---|
| `conversations` | `id UUID PK`, `workspace_id UUID`, `owner_id UUID`, `title VARCHAR(200)`, `created_at`, `updated_at` | `idx_conversations_workspace_owner (workspace_id, owner_id)` |
| `messages` | `id UUID PK`, `conversation_id FK ON DELETE CASCADE`, `role CHECK ('USER', 'ASSISTANT')`, `content TEXT`, `citations JSONB`, `model_used`, `latency_ms`, `idempotency_key` | `idx_messages_conversation_created (conversation_id, created_at)`, `uq_messages_conv_idempotency` (partial unique `WHERE idempotency_key IS NOT NULL`) |
| `processed_events` | `event_id UUID PK`, `processed_at TIMESTAMPTZ` | Primary key (`ON CONFLICT DO NOTHING` for idempotent Kafka consumption) |
| Redis `rag:ws:{workspaceId}:ver` | Monotonically increasing integer version (`INCR`) | Invalidates all workspace Q&A keys in `O(1)` without `KEYS *` |
| Redis `rag:qa:{workspaceId}:{ver}:{sha256}` | JSON `CachedAnswer` (`answer`, `citations`, `modelUsed`) | TTL `10 minutes` (`memora.cache.ttl-minutes`) |

### 3.3. Package & Class Structure (`com.tuandatswe.memora.chat`)

| Package | Key Classes | Responsibility |
|---|---|---|
| `config` | `ChatConfig`, `KnowledgeApiProperties`, `RagProperties`, `GeminiProperties`, `OllamaProperties`, `ResilienceProperties`, `CacheProperties` | Top-level `@ConfigurationProperties` records and dedicated `knowledgeRestClient` / `geminiRestClient` / `ollamaRestClient` beans with explicit timeouts. |
| `common` | `ApiExceptionHandler`, `ResourceNotFoundException` | Centralized RFC 7807 `ProblemDetail` error mapping (`404`, `400`, `502 Bad Gateway`). |
| `retrieval` | `KnowledgeSearchClient`, `RetrievedChunk` | Synchronous HTTP client calling `knowledge-api`'s internal search endpoint. |
| `cache` | `QaCacheService`, `CachedAnswer`, `ProcessedEventRepository`, `WorkspaceCacheInvalidationListener` | Versioned Redis Q&A cache (fail-open on Redis errors) and idempotent Kafka consumer (`chat-cache-group`) on `document.processed` (`READY`) & `document.deleted`. |
| `ai` | `QueryEmbeddingProvider`, `LlmProvider`, `GeminiQueryEmbeddingProvider`, `GeminiLlmProvider`, `OllamaQueryEmbeddingProvider`, `OllamaLlmProvider`, `ResilientAiGateway`, `RagPromptBuilder` | Hybrid AI Port/Adapter implementations selected independently via `memora.ai.embedding-provider` and `memora.ai.chat-provider` (`gemini` | `ollama`, falling back to `memora.ai.provider` / `MEMORA_AI_PROVIDER`), Resilience4j Circuit Breaker + TimeLimiter + graceful fallback gateway (Java 25 Virtual Threads), and grounded prompt builder. |
| `conversation` | `controller/ChatController`, `service/ChatService`, `repository/*`, `entity/Conversation`, `entity/Message`, `entity/MessageRole`, `dto/*` | Conversation & message persistence (`@ColumnTransformer(write = "?::jsonb")` for citations), idempotency lookup, cache-aside RAG orchestration (never caches fallback/empty answers). |

### 3.4. Automated Tests
- `RagPromptBuilderTest`: Unit tests verifying numbered source formatting (`[1] (file: ..., page ...)`), handling of `null` page numbers for `.md`/`.txt`, and system prompt grounding rules.
- `ResilientAiGatewayTest`: Unit tests verifying happy-path LLM generation, Circuit Breaker transitioning to `OPEN` and short-circuiting after repeated failures, and `TimeLimiter` timeout fallback returning retrieved source references.
- `QaCacheServiceTest`: Unit tests verifying question normalization, versioned key generation, TTL writes, `O(1)` `INCR` invalidation, and fail-open behavior when Redis is unavailable.
- `WorkspaceCacheInvalidationListenerTest`: Unit tests verifying `READY` / `document.deleted` cache invalidation, ignoring `FAILED` events, and skipping duplicate `eventId` deliveries.
- `OllamaProvidersTest`: Unit tests verifying Ollama `/api/embed` & `/api/chat` JSON contracts and `@ConditionalOnProperty` switching between Gemini and Ollama.
- `ChatPersistenceIntegrationTest`: Testcontainers (`postgres:16-alpine`) integration test verifying Flyway migration, `JSONB` citations persistence, and partial unique index enforcement for `idempotency_key`.

---

## 4. Examples & Payloads

### Ask a Question (`POST /api/v1/conversations/{conversationId}/messages`)
```json
// Request (optional header: X-Idempotency-Key: req-001)
{
  "question": "How does Kafka guarantee message ordering?"
}

// Response 200 OK
{
  "messageId": "9c21...",
  "answer": "Kafka guarantees message ordering only within a single partition, so events with the same partition key are routed to the same partition [1].",
  "citations": [
    {
      "index": 1,
      "documentId": "a12b...",
      "fileName": "architecture-guide.pdf",
      "pageNumber": 4,
      "snippet": "Kafka guarantees message ordering only within a single partition..."
    }
  ],
  "modelUsed": "gemini-2.5-flash",
  "cacheHit": false,
  "latencyMs": 1420
}
```

---

## 5. Error Handling & Edge Cases

| Scenario | Handling |
|---|---|
| Duplicate request with same `X-Idempotency-Key` | Returns the previously saved `ASSISTANT` message without re-calling `knowledge-api` or Gemini. |
| No `READY` chunks found in the workspace | Skips the LLM call and returns a polite grounded response (`modelUsed: "none"`, `citations: []`). |
| Conversation not found or belongs to another owner | `ResourceNotFoundException` → HTTP `404 Not Found` (`ProblemDetail`). |
| Missing `GEMINI_API_KEY` or empty Gemini response | `IllegalStateException` → HTTP `502 Bad Gateway` (`Downstream Service Error`). |
| LLM outage, timeout (> `15s`), or `OPEN` Circuit Breaker | `ResilientAiGateway` (Resilience4j `CircuitBreaker` + `TimeLimiter`) short-circuits and returns a polite fallback answer (`modelUsed: "fallback"`) **together with the top-K `citations`** retrieved from `knowledge-api` so the user can still inspect the relevant excerpts. |

---

## 6. Conventions & Evolution Notes
- **Environment Configuration:** `application.yaml` imports root `.env` automatically via `spring.config.import`. Key variables (see `.env.example`): `CHAT_DB_*`, `KNOWLEDGE_API_BASE_URL`, `MEMORA_EMBEDDING_PROVIDER` (`gemini` | `ollama`), `MEMORA_CHAT_PROVIDER` (`gemini` | `ollama`, legacy fallback: `MEMORA_AI_PROVIDER`), `GEMINI_API_KEY`, `GEMINI_EMBEDDING_MODEL`, `GEMINI_CHAT_MODEL`, `OLLAMA_BASE_URL`, `OLLAMA_EMBEDDING_MODEL`, `OLLAMA_CHAT_MODEL`.
- **Phase 4 Planned Upgrades:**
  - Add Micrometer custom metrics (`rag_qa_cache_requests_total`, `rag_llm_request_duration_seconds`) and OpenTelemetry tracing.
