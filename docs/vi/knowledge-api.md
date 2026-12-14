> **Language:** [English](../en/knowledge-api.md) | [Tiếng Việt](../vi/knowledge-api.md)

# Knowledge API (`services/knowledge-api`)

> **Tóm tắt:** Microservice nghiệp vụ cốt lõi quản lý Workspace, luồng upload tài liệu qua MinIO Presigned URL, điều phối Kafka qua Transactional Outbox và cung cấp Internal Hybrid Search (`pgvector` + Full-Text Search + RRF).  
> **Phạm vi:** `services/knowledge-api` (`com.tuandatswe.memora.knowledge`, cổng `8081`) · **Phase:** `Phase 1–2`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Bài toán giải quyết:** Cung cấp lớp API online nhẹ để quản lý các Workspace độc lập và vòng đời tài liệu mà không phải đọc/truyền file nhị phân nặng qua API server, cũng không chặn request HTTP chờ parse PDF hay gọi Embedding API.
- **Ranh giới sở hữu dữ liệu:**
  - **Sở hữu:** `Knowledge DB` (`PostgreSQL 16 + pgvector`, cổng `5432`, Flyway migration `V1__init_knowledge_schema.sql`) và bucket MinIO (`memora-documents`) cho việc cấp Presigned URL & xác minh file.
  - **Không sở hữu:** Bảng tài khoản người dùng (chỉ lưu `owner_id UUID`), lịch sử hội thoại (`Chat DB`), hay tác vụ parse PDF/embedding nặng (`document-processor`).
- **Quy tắc kiến trúc bắt buộc:**
  - **Claim Check + Presigned URL:** Client upload thẳng file lên MinIO bằng PUT URL tạm thời (hết hạn sau `10 phút`); bước `/confirm` gọi `statObject()` xác nhận file tồn tại rồi mới bắn `document.uploaded`.
  - **Chủ sở hữu Migration duy nhất:** Chỉ `knowledge-api` chạy Flyway cho `Knowledge DB` (`ddl-auto: validate`, `open-in-view: false`).
  - **Cô lập đa Workspace:** Mọi API public đều kiểm tra `ownerId`, và mọi câu SQL search bắt buộc có `WHERE c.workspace_id = ? AND d.status = 'READY'`.
  - **Ranh giới Internal API:** Đường dẫn `/internal/v1/**` chỉ dành cho `chat-service` gọi nội bộ, không mở qua `api-gateway` ở Phase 3.

---

## 2. Kiến trúc & Luồng hoạt động

```mermaid
sequenceDiagram
    actor Client
    participant KAPI as knowledge-api (:8081)
    participant MinIO as MinIO (:9000)
    participant KDB as Knowledge DB (pgvector)
    participant Kafka as Apache Kafka
    participant Worker as document-processor

    Client->>KAPI: POST /api/v1/workspaces/{wsId}/documents/upload-url
    KAPI->>KDB: Lưu Document (status = UPLOADING)
    KAPI->>MinIO: Sinh Presigned PUT URL (10 phút)
    KAPI-->>Client: 201 Created (documentId, uploadUrl)

    Client->>MinIO: PUT file thẳng lên uploadUrl
    Client->>KAPI: POST /api/v1/workspaces/{wsId}/documents/{docId}/confirm
    KAPI->>MinIO: statObject(storageKey)
    KAPI->>KDB: TX: Cập nhật Document (PENDING) + Ghi outbox_events (PENDING)
    KAPI-->>Client: 202 Accepted

    loop OutboxRelayWorker (mỗi 1s, FOR UPDATE SKIP LOCKED)
        KAPI->>KDB: Khóa & lấy lô PENDING
        KAPI--)Kafka: Bắn document.uploaded (key = documentId)
        KAPI->>KDB: Đánh dấu outbox_events = PUBLISHED
    end

    Kafka--)Worker: Consume document.uploaded
    Worker--)Kafka: Bắn document.processed (READY / FAILED)
    Kafka--)KAPI: DocumentProcessedListener cập nhật trạng thái Document
```

---

## 3. Thành phần chính & Hợp đồng

### 3.1. Danh sách REST API Endpoints

| Method | Đường dẫn | Mã HTTP | Controller | Mô tả |
|---|---|---|---|---|
| `POST` | `/api/v1/workspaces` | `201` | `WorkspaceController` | Tạo workspace mới theo `X-Owner-Id` (Phase 1 mặc định dùng dev UUID nếu không truyền). |
| `GET` | `/api/v1/workspaces` | `200` | `WorkspaceController` | Liệt kê workspace của người dùng, mới nhất lên đầu. |
| `POST` | `/api/v1/workspaces/{workspaceId}/documents/upload-url` | `201` | `DocumentController` | Validate đuôi file (`.pdf`, `.md`, `.txt`) & dung lượng tối đa (`20MB`), tạo bản ghi `UPLOADING`, trả Presigned PUT URL. |
| `POST` | `/api/v1/workspaces/{workspaceId}/documents/{documentId}/confirm` | `202` | `DocumentController` | Kiểm tra object trên MinIO qua `statObject()`, chuyển `PENDING`, bắn `document.uploaded`. |
| `GET` | `/api/v1/workspaces/{workspaceId}/documents` | `200` | `DocumentController` | Danh sách tài liệu (ẩn các bản ghi `DELETED`) và trạng thái trong workspace. |
| `DELETE` | `/api/v1/workspaces/{workspaceId}/documents/{documentId}` | `202` | `DocumentController` | Đánh dấu `DELETING` (idempotent) và ghi `document.deleted` vào Outbox để xóa chunks & file MinIO bất đồng bộ. |
| `POST` | `/internal/v1/workspaces/{workspaceId}/search` | `200` | `InternalSearchController` | **Internal API:** Hybrid Search kết hợp Cosine Similarity (`pgvector` HNSW) + PostgreSQL Full-Text Search (`content_tsv`) bằng Reciprocal Rank Fusion (RRF, $k = 60$) trên các chunk `READY`. |

### 3.2. Cấu trúc Database (`V1__init_knowledge_schema.sql`, `V2__add_outbox_events.sql`)

| Bảng | Cột & Ràng buộc chính | Indexes |
|---|---|---|
| `workspaces` | `id UUID PK`, `owner_id UUID`, `name VARCHAR(120)`, `created_at TIMESTAMPTZ` | `idx_workspaces_owner_id (owner_id)` |
| `documents` | `id UUID PK`, `workspace_id FK`, `storage_key UNIQUE`, `size_bytes > 0`, `status CHECK (...)`, `chunk_count`, `embedding_model`, `error_message`, `version BIGINT` (`@Version`) | `idx_documents_workspace_status (workspace_id, status)` |
| `document_chunks` | `id UUID PK`, `workspace_id UUID` (phi chuẩn hóa), `document_id FK`, `document_version`, `chunk_index`, `page_number`, `content`, `embedding vector(768)`, `content_tsv tsvector GENERATED STORED`, `UNIQUE (document_id, document_version, chunk_index)` | `idx_document_chunks_workspace_doc`, `idx_document_chunks_embedding_hnsw` (HNSW `vector_cosine_ops`), `idx_document_chunks_content_tsv_gin` (GIN) |
| `outbox_events` | `id UUID PK`, `aggregate_type`, `aggregate_id`, `topic`, `partition_key`, `event_type`, `payload JSONB`, `status CHECK ('PENDING', 'PUBLISHED', 'FAILED')`, `retry_count`, `last_error`, `created_at`, `published_at` | `idx_outbox_events_pending_created (created_at) WHERE status = 'PENDING'` (partial index) |

### 3.3. Cấu trúc Package & Class (`com.tuandatswe.memora.knowledge`)

| Package | Class chính | Trách nhiệm |
|---|---|---|
| `config` | `MinioConfig`, `MinioProperties`, `UploadProperties`, `OutboxProperties` | `@ConfigurationProperties` dạng `record` và bean `MinioClient`. |
| `common` | `ApiExceptionHandler`, `ResourceNotFoundException`, `InvalidRequestException` | Chuẩn hóa lỗi HTTP theo RFC 7807 (`ProblemDetail`). |
| `workspace` | `controller/WorkspaceController`, `service/WorkspaceService`, `repository/WorkspaceRepository`, `entity/Workspace`, `dto/*` | Tạo/liệt kê workspace và kiểm tra quyền sở hữu. |
| `document` | `controller/DocumentController`, `service/DocumentService`, `service/MinioStorageService`, `messaging/DocumentEventPublisher`, `messaging/DocumentProcessedListener`, `entity/Document`, `entity/DocumentStatus`, `dto/*` | Vòng đời Presigned URL, kiểm tra MinIO, ghi outbox, lắng nghe Kafka và quản lý chuyển trạng thái domain (`markPending`, `markReady`, `markFailed`). |
| `outbox` | `entity/OutboxEvent`, `entity/OutboxStatus`, `repository/OutboxEventRepository`, `service/OutboxService`, `relay/OutboxRelayService`, `relay/OutboxRelayWorker` | Ghi Transactional Outbox (`Propagation.MANDATORY`) và relay nền sang Kafka dùng `FOR UPDATE SKIP LOCKED` kèm cơ chế đếm retry/lỗi. |
| `search` | `controller/InternalSearchController`, `service/SearchService`, `service/RrfRankMerger`, `repository/VectorSearchRepository`, `dto/*` | Kiểm tra đúng `768` chiều, giới hạn `topK` (`1..20`), truy xuất ứng viên song song (`pgvector` HNSW + PostgreSQL `plainto_tsquery` GIN) và gộp hạng bằng RRF ($k = 60$). |

### 3.4. Kiểm thử tự động
- `DocumentStateTest`: Unit test kiểm tra các quy tắc chuyển trạng thái hợp lệ/không hợp lệ của `Document` (`markPending`, `markReady`, `markFailed`, `markDeleting`).
- `OutboxEventTest`: Unit test kiểm tra chuyển trạng thái `PUBLISHED`, đếm `retryCount`, cắt gọn `lastError` và đánh dấu `FAILED`.
- `RrfRankMergerTest`: Unit test kiểm tra công thức RRF ($k = 60$), ưu tiên chunk xuất hiện ở cả 2 danh sách, fallback khi FTS rỗng và cắt theo `topK`.
- `KnowledgeVectorSearchIntegrationTest`: Integration test với Testcontainers (`pgvector/pgvector:pg16`) kiểm chứng xếp hạng Hybrid RRF, cô lập `workspace_id` và lọc trạng thái `READY`.
- `OutboxRelayIntegrationTest`: Integration test với Testcontainers kiểm chứng commit nguyên tử `Document` + `OutboxEvent`, ràng buộc `Propagation.MANDATORY`, relay sang Kafka thành `PUBLISHED`, và cơ chế retry sang `FAILED`.

---

## 4. Ví dụ sử dụng & Cấu trúc dữ liệu

### Xin Upload URL (`POST /api/v1/workspaces/{workspaceId}/documents/upload-url`)
```json
// Request
{
  "fileName": "architecture-guide.pdf",
  "contentType": "application/pdf",
  "sizeBytes": 1048576
}

// Response 201 Created
{
  "documentId": "a12b34c5-1111-2222-3333-444455556666",
  "storageKey": "f98e76d5-aaaa-bbbb-cccc-ddddeeeeffff/a12b34c5-1111-2222-3333-444455556666/architecture-guide.pdf",
  "uploadUrl": "http://localhost:9000/memora-documents/...",
  "expiresInSeconds": 600
}
```

### Internal Vector Search (`POST /internal/v1/workspaces/{workspaceId}/search`)
```json
// Request
{
  "queryText": "Kafka đảm bảo thứ tự message như thế nào?",
  "queryEmbedding": [0.012, -0.044, "... (768 số)"],
  "topK": 5
}

// Response 200 OK
{
  "chunks": [
    {
      "chunkId": "7f3c...",
      "documentId": "a12b...",
      "fileName": "architecture-guide.pdf",
      "pageNumber": 4,
      "content": "Kafka chỉ đảm bảo thứ tự message trong cùng một partition...",
      "score": 0.89
    }
  ]
}
```

---

## 5. Xử lý lỗi & Các trường hợp biên

| Tình huống | Cách xử lý |
|---|---|
| Đuôi file không hỗ trợ hoặc dung lượng > `20MB` | Ném `InvalidRequestException` → HTTP `400 Bad Request` (`ProblemDetail`). |
| Gọi `/confirm` khi chưa đẩy file lên MinIO | `MinioStorageService.statObject()` ném `InvalidRequestException` → HTTP `400 Bad Request`. |
| Gọi `/confirm` 2 lần trên cùng 1 tài liệu | `Document.markPending()` từ chối nếu trạng thái không phải `UPLOADING` (`IllegalStateException` → HTTP `400`). |
| Workspace không tồn tại hoặc thuộc user khác | Ném `ResourceNotFoundException` → HTTP `404 Not Found` (tránh lộ sự tồn tại của ID workspace khác). |
| Vector tìm kiếm sai số chiều (khác `768`) | `SearchService` ném `InvalidRequestException` → HTTP `400 Bad Request`. |
| Kafka tạm thời mất kết nối lúc `/confirm` | Đã xử lý bằng **Transactional Outbox**: `Document(PENDING)` và `outbox_events(PENDING)` commit nguyên tử; `OutboxRelayWorker` tự retry tối đa `max-retries` (`5`) trước khi đánh dấu `FAILED`. |
| Nhiều Pod `knowledge-api` cùng quét `outbox_events` song song | `OutboxEventRepository.findPendingBatchForUpdate()` dùng `FOR UPDATE SKIP LOCKED` của PostgreSQL nên các Pod không bao giờ bốc trùng cùng 1 dòng. |

---

## 6. Quy ước & Lưu ý nâng cấp
- **Cấu hình môi trường:** `application.yaml` tự nạp file `.env` ở root qua `spring.config.import`. Xem các biến mẫu trong `.env.example`: `KNOWLEDGE_DB_HOST`, `KNOWLEDGE_DB_PORT`, `KNOWLEDGE_DB_NAME`, `KNOWLEDGE_DB_USER`, `KNOWLEDGE_DB_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS`, `MINIO_ENDPOINT`, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `MINIO_BUCKET`.
- **Kế hoạch nâng cấp Phase 3 & 4:**
  - Tích hợp xác thực JWT từ `api-gateway` (thay fallback `X-Owner-Id` bằng `sub` claim).
  - Gắn Micrometer custom metrics (`rag_retrieval_duration_seconds`) và OpenTelemetry tracing.
