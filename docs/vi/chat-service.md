> **Language:** [English](../en/chat-service.md) | [Tiếng Việt](../vi/chat-service.md)

# Chat Service (`services/chat-service`)

> **Tóm tắt:** Microservice hỏi đáp RAG quản lý các phiên hội thoại theo Workspace, sinh câu trả lời bám sát tài liệu kèm trích dẫn nguồn và lưu lịch sử trên `Chat DB` tách biệt.  
> **Phạm vi:** `services/chat-service` (`com.tuandatswe.memora.chat`, cổng `8082`) · **Phase:** `Phase 1–3`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Bài toán giải quyết:** Cho phép người dùng đặt câu hỏi ngôn ngữ tự nhiên trong phạm vi một Workspace, gọi `knowledge-api` truy xuất top-K đoạn tài liệu liên quan, sinh câu trả lời kèm trích dẫn chính xác tên file/số trang và lưu lịch sử hội thoại.
- **Ranh giới sở hữu dữ liệu:**
  - **Sở hữu:** `Chat DB` (`PostgreSQL 16`, cổng `5433`, Flyway migration `V1__init_chat_schema.sql`) lưu `conversations` và `messages` (bao gồm `citations` dạng `JSONB`).
  - **Không sở hữu:** `Knowledge DB` hay MinIO. Chỉ lưu `workspace_id UUID` mà không tạo khóa ngoại xuyên database.
- **Quy tắc kiến trúc bắt buộc:**
  - **Cô lập dịch vụ tuyệt đối:** Không bao giờ query trực tiếp `Knowledge DB` và không bao giờ gọi `document-processor`. Mọi truy xuất ngữ cảnh đi qua `RestClient` tới `/internal/v1/workspaces/{workspaceId}/search` của `knowledge-api`.
  - **Đồng bộ không gian Embedding bất đối xứng:** Embed câu hỏi bằng đúng model (`gemini-embedding-001`) và số chiều (`768`) như `document-processor`, nhưng dùng `taskType = RETRIEVAL_QUERY`.
  - **Timeout riêng & Không mở Transaction khi gọi HTTP ngoài:** Dùng 2 bean `RestClient` tách biệt từ `builder.clone()` (`knowledgeRestClient`: connect 3s / read 5s; `geminiRestClient`: connect 5s / read 30s). `ChatService.askQuestion()` cố ý **không** gắn `@Transactional` để tránh giữ kết nối DB trong suốt thời gian chờ Gemini.

---

## 2. Kiến trúc & Luồng hoạt động

```mermaid
sequenceDiagram
    actor Client
    participant Chat as chat-service (:8082)
    participant ChatDB as Chat DB (:5433)
    participant Gemini as Gemini API
    participant KAPI as knowledge-api (:8081)

    Client->>Chat: POST /api/v1/conversations/{convId}/messages (X-Idempotency-Key?)
    Chat->>ChatDB: Kiểm tra quyền sở hữu & idempotency key
    Chat->>ChatDB: Lưu tin nhắn USER
    Chat->>Gemini: embedContent (RETRIEVAL_QUERY, 768d)
    Gemini-->>Chat: queryEmbedding
    Chat->>KAPI: POST /internal/v1/workspaces/{wsId}/search (topK=5)
    KAPI-->>Chat: Top-K RetrievedChunks (fileName, pageNumber, content)
    alt Có chunks phù hợp
        Chat->>Gemini: generateContent (system prompt chặt + context đánh số)
        Gemini-->>Chat: Câu trả lời kèm trích dẫn [1], [2]
    else Không có chunks
        Chat->>Chat: Trả thông báo không tìm thấy tài liệu (bỏ qua gọi LLM)
    end
    Chat->>ChatDB: Lưu tin nhắn ASSISTANT (citations JSONB, modelUsed, latencyMs)
    Chat-->>Client: 200 OK (AskQuestionResponse)
```

---

## 3. Thành phần chính & Hợp đồng

### 3.1. Danh sách REST API Endpoints

| Method | Đường dẫn | Mã HTTP | Controller | Mô tả |
|---|---|---|---|---|
| `POST` | `/api/v1/workspaces/{workspaceId}/conversations` | `201` | `ChatController` | Tạo phiên hội thoại mới gắn với `workspaceId` và `X-Owner-Id`. |
| `GET` | `/api/v1/workspaces/{workspaceId}/conversations` | `200` | `ChatController` | Liệt kê hội thoại của user trong workspace, sắp xếp theo `updated_at DESC`. |
| `POST` | `/api/v1/conversations/{conversationId}/messages` | `200` | `ChatController` | Gửi câu hỏi RAG (hỗ trợ header `X-Idempotency-Key` chống gọi trùng LLM). |
| `GET` | `/api/v1/conversations/{conversationId}/messages` | `200` | `ChatController` | Lấy toàn bộ lịch sử tin nhắn và trích dẫn theo thứ tự thời gian. |

### 3.2. Cấu trúc Database (`V1__init_chat_schema.sql`, `V2__add_processed_events.sql`) & Khóa Redis

| Kho / Bảng | Cột / Mẫu khóa chính | Indexes / TTL |
|---|---|---|
| `conversations` | `id UUID PK`, `workspace_id UUID`, `owner_id UUID`, `title VARCHAR(200)`, `created_at`, `updated_at` | `idx_conversations_workspace_owner (workspace_id, owner_id)` |
| `messages` | `id UUID PK`, `conversation_id FK ON DELETE CASCADE`, `role CHECK ('USER', 'ASSISTANT')`, `content TEXT`, `citations JSONB`, `model_used`, `latency_ms`, `idempotency_key` | `idx_messages_conversation_created (conversation_id, created_at)`, `uq_messages_conv_idempotency` (partial unique `WHERE idempotency_key IS NOT NULL`) |
| `processed_events` | `event_id UUID PK`, `processed_at TIMESTAMPTZ` | Primary key (`ON CONFLICT DO NOTHING` đảm bảo Kafka consumer Idempotent) |
| Redis `rag:ws:{workspaceId}:ver` | Số nguyên phiên bản tăng dần (`INCR`) | Vô hiệu hóa toàn bộ cache workspace trong `O(1)` không cần `KEYS *` |
| Redis `rag:qa:{workspaceId}:{ver}:{sha256}` | JSON `CachedAnswer` (`answer`, `citations`, `modelUsed`) | TTL `10 phút` (`memora.cache.ttl-minutes`) |

### 3.3. Cấu trúc Package & Class (`com.tuandatswe.memora.chat`)

| Package | Class chính | Trách nhiệm |
|---|---|---|
| `config` | `ChatConfig`, `KnowledgeApiProperties`, `RagProperties`, `GeminiProperties`, `OllamaProperties`, `ResilienceProperties`, `CacheProperties` | Các record `@ConfigurationProperties` top-level và 3 bean `knowledgeRestClient` / `geminiRestClient` / `ollamaRestClient` có timeout riêng. |
| `common` | `ApiExceptionHandler`, `ResourceNotFoundException` | Chuẩn hóa lỗi HTTP theo RFC 7807 (`404`, `400`, `502 Bad Gateway`). |
| `retrieval` | `KnowledgeSearchClient`, `RetrievedChunk` | HTTP client đồng bộ gọi endpoint search nội bộ của `knowledge-api`. |
| `cache` | `QaCacheService`, `CachedAnswer`, `ProcessedEventRepository`, `WorkspaceCacheInvalidationListener` | Versioned Redis Q&A Cache (fail-open khi Redis lỗi) và Kafka consumer Idempotent (`chat-cache-group`) trên `document.processed` (`READY`) & `document.deleted`. |
| `ai` | `QueryEmbeddingProvider`, `LlmProvider`, `GeminiQueryEmbeddingProvider`, `GeminiLlmProvider`, `OllamaQueryEmbeddingProvider`, `OllamaLlmProvider`, `ResilientAiGateway`, `RagPromptBuilder` | Bộ Port/Adapter Hybrid AI chọn độc lập qua `memora.ai.embedding-provider` và `memora.ai.chat-provider` (`gemini` | `ollama`, fallback về `memora.ai.provider` / `MEMORA_AI_PROVIDER`), lớp bảo vệ Resilience4j Circuit Breaker + TimeLimiter (Virtual Threads Java 25) + Fallback trả kèm trích dẫn, và bộ ghép prompt. |
| `conversation` | `controller/ChatController`, `service/ChatService`, `repository/*`, `entity/Conversation`, `entity/Message`, `entity/MessageRole`, `dto/*` | Lưu hội thoại & tin nhắn (`@ColumnTransformer(write = "?::jsonb")` cho `citations`), kiểm tra idempotency và điều phối RAG kết hợp cache-aside (không cache câu trả lời fallback/rỗng). |

### 3.4. Kiểm thử tự động
- `RagPromptBuilderTest`: Unit test kiểm tra định dạng nguồn đánh số `[1] (file: ..., page ...)`, xử lý `pageNumber = null` cho `.md`/`.txt` và quy tắc grounding trong system prompt.
- `ResilientAiGatewayTest`: Unit test kiểm tra luồng thành công, Circuit Breaker tự mở mạch (`OPEN`) và short-circuit khi lỗi lặp lại, và `TimeLimiter` kích hoạt fallback khi LLM treo quá thời gian quy định.
- `QaCacheServiceTest`: Unit test kiểm tra chuẩn hóa câu hỏi, sinh khóa theo phiên bản, ghi TTL, xóa cache `O(1)` bằng `INCR`, và hành vi fail-open khi Redis mất kết nối.
- `WorkspaceCacheInvalidationListenerTest`: Unit test kiểm tra xóa cache khi nhận `READY` / `document.deleted`, bỏ qua `FAILED`, và bỏ qua `eventId` trùng lặp.
- `OllamaProvidersTest`: Unit test kiểm tra hợp đồng JSON `/api/embed` & `/api/chat` của Ollama và chuyển đổi `@ConditionalOnProperty` giữa Gemini và Ollama.
- `ChatPersistenceIntegrationTest`: Integration test với Testcontainers (`postgres:16-alpine`) kiểm chứng Flyway migration, lưu/đọc `citations` kiểu `JSONB` và ràng buộc partial unique index của `idempotency_key`.

---

## 4. Ví dụ sử dụng & Cấu trúc dữ liệu

### Gửi câu hỏi (`POST /api/v1/conversations/{conversationId}/messages`)
```json
// Request (header tùy chọn: X-Idempotency-Key: req-001)
{
  "question": "Kafka đảm bảo thứ tự message như thế nào?"
}

// Response 200 OK
{
  "messageId": "9c21...",
  "answer": "Kafka chỉ đảm bảo thứ tự message trong cùng một partition, vì vậy các event có cùng partition key sẽ được định tuyến vào cùng một partition [1].",
  "citations": [
    {
      "index": 1,
      "documentId": "a12b...",
      "fileName": "architecture-guide.pdf",
      "pageNumber": 4,
      "snippet": "Kafka chỉ đảm bảo thứ tự message trong cùng một partition..."
    }
  ],
  "modelUsed": "gemini-2.5-flash",
  "cacheHit": false,
  "latencyMs": 1420
}
```

---

## 5. Xử lý lỗi & Các trường hợp biên

| Tình huống | Cách xử lý |
|---|---|
| Gửi trùng request với cùng `X-Idempotency-Key` | Trả về luôn tin nhắn `ASSISTANT` đã lưu trước đó mà không gọi lại `knowledge-api` hay Gemini. |
| Workspace chưa có chunk nào ở trạng thái `READY` | Bỏ qua bước gọi LLM và trả thông báo lịch sự (`modelUsed: "none"`, `citations: []`). |
| Hội thoại không tồn tại hoặc thuộc user khác | Ném `ResourceNotFoundException` → HTTP `404 Not Found` (`ProblemDetail`). |
| Thiếu `GEMINI_API_KEY` hoặc Gemini trả rỗng | `IllegalStateException` → HTTP `502 Bad Gateway` (`Downstream Service Error`). |
| LLM sập, treo quá `15s` hoặc Circuit Breaker đang `OPEN` | `ResilientAiGateway` (Resilience4j `CircuitBreaker` + `TimeLimiter`) tự ngắt mạch và trả về thông báo lịch sự (`modelUsed: "fallback"`) **kèm đầy đủ top-K `citations`** đã tìm được từ `knowledge-api` để user tự đọc trực tiếp. |

---

## 6. Quy ước & Lưu ý nâng cấp
- **Cấu hình môi trường:** `application.yaml` tự nạp file `.env` ở root qua `spring.config.import`. Xem các biến mẫu trong `.env.example`: `CHAT_DB_*`, `KNOWLEDGE_API_BASE_URL`, `MEMORA_EMBEDDING_PROVIDER` (`gemini` | `ollama`), `MEMORA_CHAT_PROVIDER` (`gemini` | `ollama`, biến cũ vẫn fallback: `MEMORA_AI_PROVIDER`), `GEMINI_API_KEY`, `GEMINI_EMBEDDING_MODEL`, `GEMINI_CHAT_MODEL`, `OLLAMA_BASE_URL`, `OLLAMA_EMBEDDING_MODEL`, `OLLAMA_CHAT_MODEL`.
- **Kế hoạch nâng cấp Phase 4:**
  - Gắn Micrometer custom metrics (`rag_qa_cache_requests_total`, `rag_llm_request_duration_seconds`) và OpenTelemetry tracing.
