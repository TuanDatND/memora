> **Language:** [English](../en/knowledge-api.md) | [Tiếng Việt](../vi/knowledge-api.md)

# Knowledge API (`services/knowledge-api`)

> **Summary:** Core domain service responsible for multi-workspace management, MinIO Presigned URL document uploads, Transactional Outbox Kafka orchestration, and internal Hybrid Search (`pgvector` + Full-Text Search + RRF).  
> **Scope:** `services/knowledge-api` (`com.tuandatswe.memora.knowledge`, port `8081`) · **Phase:** `Phase 1–2`

---

## 1. Overview & Design Principles
- **Problem Solved:** Provides a lightweight online API for managing isolated workspaces and document lifecycles without streaming large binary files through the API server or blocking HTTP requests on slow PDF parsing/embedding.
- **Data Ownership & Boundaries:**
  - **Owns:** `Knowledge DB` (`PostgreSQL 16 + pgvector`, port `5432`, Flyway migrations `V1__init_knowledge_schema.sql`) and MinIO object storage (`memora-documents` bucket) for presigned upload & verification.
  - **Does NOT own:** User accounts/auth tables (stores only `owner_id UUID`), conversation history (`Chat DB`), or heavy PDF parsing/embedding workloads (`document-processor`).
- **Architectural Rules:**
  - **Claim Check + Presigned URL:** Clients upload files directly to MinIO via a short-lived PUT URL (`10 minutes`); `/confirm` verifies object existence with `statObject()` before emitting `document.uploaded`.
  - **Single Migration Owner:** `knowledge-api` is the sole owner of Flyway schema migrations for `Knowledge DB` (`ddl-auto: validate`, `open-in-view: false`).
  - **Multi-Workspace Isolation:** Every workspace/document API checks `ownerId`, and every search query enforces `WHERE c.workspace_id = ? AND d.status = 'READY'`.
  - **Internal Retrieval Boundary:** `/internal/v1/**` is reserved for service-to-service calls from `chat-service` and must not be exposed through `api-gateway` in Phase 3.

---

## 2. Architecture & Flow

```mermaid
sequenceDiagram
    actor Client
    participant KAPI as knowledge-api (:8081)
    participant MinIO as MinIO (:9000)
    participant KDB as Knowledge DB (pgvector)
    participant Kafka as Apache Kafka
    participant Worker as document-processor

    Client->>KAPI: POST /api/v1/workspaces/{wsId}/documents/upload-url
    KAPI->>KDB: Insert Document (status = UPLOADING)
    KAPI->>MinIO: Generate Presigned PUT URL (10m)
    KAPI-->>Client: 201 Created (documentId, uploadUrl)

    Client->>MinIO: PUT file directly to uploadUrl
    Client->>KAPI: POST /api/v1/workspaces/{wsId}/documents/{docId}/confirm
    KAPI->>MinIO: statObject(storageKey)
    KAPI->>KDB: TX: Update Document (PENDING) + Insert outbox_events (PENDING)
    KAPI-->>Client: 202 Accepted

    loop OutboxRelayWorker (every 1s, FOR UPDATE SKIP LOCKED)
        KAPI->>KDB: Claim PENDING batch
        KAPI--)Kafka: Publish document.uploaded (key = documentId)
        KAPI->>KDB: Mark outbox_events = PUBLISHED
    end

    Kafka--)Worker: Consume document.uploaded
    Worker--)Kafka: Publish document.processed (READY / FAILED)
    Kafka--)KAPI: DocumentProcessedListener updates Document status
```

---

## 3. Core Components & Contracts

### 3.1. REST API Endpoints

| Method | Path | Status | Controller | Description |
|---|---|---|---|---|
| `POST` | `/api/v1/workspaces` | `201` | `WorkspaceController` | Create a workspace owned by `X-Owner-Id` (defaults to dev UUID in Phase 1). |
| `GET` | `/api/v1/workspaces` | `200` | `WorkspaceController` | List workspaces owned by the caller, newest first. |
| `POST` | `/api/v1/workspaces/{workspaceId}/documents/upload-url` | `201` | `DocumentController` | Validate extension (`.pdf`, `.md`, `.txt`) & max size (`20MB`), create `UPLOADING` record, return Presigned PUT URL. |
| `POST` | `/api/v1/workspaces/{workspaceId}/documents/{documentId}/confirm` | `202` | `DocumentController` | Verify uploaded object via MinIO `statObject()`, mark `PENDING`, publish `document.uploaded`. |
| `GET` | `/api/v1/workspaces/{workspaceId}/documents` | `200` | `DocumentController` | List non-`DELETED` documents and statuses in a workspace. |
| `DELETE` | `/api/v1/workspaces/{workspaceId}/documents/{documentId}` | `202` | `DocumentController` | Idempotently mark document `DELETING` and enqueue `document.deleted` via Outbox for async chunk & MinIO cleanup. |
| `POST` | `/internal/v1/workspaces/{workspaceId}/search` | `200` | `InternalSearchController` | **Internal API:** Hybrid Search combining `pgvector` HNSW cosine similarity + PostgreSQL Full-Text Search (`content_tsv`) via Reciprocal Rank Fusion (RRF, $k = 60$) over `READY` chunks. |

### 3.2. Database Schema (`V1__init_knowledge_schema.sql`, `V2__add_outbox_events.sql`)

| Table | Key Columns & Constraints | Indexes |
|---|---|---|
| `workspaces` | `id UUID PK`, `owner_id UUID`, `name VARCHAR(120)`, `created_at TIMESTAMPTZ` | `idx_workspaces_owner_id (owner_id)` |
| `documents` | `id UUID PK`, `workspace_id FK`, `storage_key UNIQUE`, `size_bytes > 0`, `status CHECK (...)`, `chunk_count`, `embedding_model`, `error_message`, `version BIGINT` (`@Version`) | `idx_documents_workspace_status (workspace_id, status)` |
| `document_chunks` | `id UUID PK`, `workspace_id UUID` (denormalized), `document_id FK`, `document_version`, `chunk_index`, `page_number`, `content`, `embedding vector(768)`, `content_tsv tsvector GENERATED STORED`, `UNIQUE (document_id, document_version, chunk_index)` | `idx_document_chunks_workspace_doc`, `idx_document_chunks_embedding_hnsw` (HNSW `vector_cosine_ops`), `idx_document_chunks_content_tsv_gin` (GIN) |
| `outbox_events` | `id UUID PK`, `aggregate_type`, `aggregate_id`, `topic`, `partition_key`, `event_type`, `payload JSONB`, `status CHECK ('PENDING', 'PUBLISHED', 'FAILED')`, `retry_count`, `last_error`, `created_at`, `published_at` | `idx_outbox_events_pending_created (created_at) WHERE status = 'PENDING'` (partial index) |

### 3.3. Package & Class Structure (`com.tuandatswe.memora.knowledge`)

| Package | Key Classes | Responsibility |
|---|---|---|
| `config` | `MinioConfig`, `MinioProperties`, `UploadProperties`, `OutboxProperties` | Type-safe `@ConfigurationProperties` records & `MinioClient` bean. |
| `common` | `ApiExceptionHandler`, `ResourceNotFoundException`, `InvalidRequestException` | Centralized RFC 7807 `ProblemDetail` error responses. |
| `workspace` | `controller/WorkspaceController`, `service/WorkspaceService`, `repository/WorkspaceRepository`, `entity/Workspace`, `dto/*` | Workspace creation, listing, and ownership enforcement. |
| `document` | `controller/DocumentController`, `service/DocumentService`, `service/MinioStorageService`, `messaging/DocumentEventPublisher`, `messaging/DocumentProcessedListener`, `entity/Document`, `entity/DocumentStatus`, `dto/*` | Presigned URL lifecycle, MinIO verification, outbox enqueueing, Kafka status listener, and domain state transitions (`markPending`, `markReady`, `markFailed`). |
| `outbox` | `entity/OutboxEvent`, `entity/OutboxStatus`, `repository/OutboxEventRepository`, `service/OutboxService`, `relay/OutboxRelayService`, `relay/OutboxRelayWorker` | Transactional Outbox persistence (`Propagation.MANDATORY`) and scheduled Kafka relay using `FOR UPDATE SKIP LOCKED` with retry/failure tracking. |
| `search` | `controller/InternalSearchController`, `service/SearchService`, `service/RrfRankMerger`, `repository/VectorSearchRepository`, `dto/*` | Dimension validation (`768`), `topK` clamping (`1..20`), dual candidate retrieval (`pgvector` HNSW + PostgreSQL `plainto_tsquery` GIN), and RRF ($k = 60$) rank fusion. |

### 3.4. Automated Tests
- `DocumentStateTest`: Unit tests verifying valid/invalid `Document` status transitions (`markPending`, `markReady`, `markFailed`, `markDeleting`).
- `OutboxEventTest`: Unit tests verifying `OutboxEvent` publish transitions, retry counting, error truncation, and `FAILED` terminal state.
- `RrfRankMergerTest`: Unit tests verifying RRF ($k = 60$) dual-list boosting, empty-FTS fallback, and `topK` truncation.
- `KnowledgeVectorSearchIntegrationTest`: Testcontainers (`pgvector/pgvector:pg16`) integration test verifying hybrid RRF ranking, `workspace_id` isolation, and `READY` status filtering.
- `OutboxRelayIntegrationTest`: Testcontainers integration test verifying atomic `Document` + `OutboxEvent` commit, `Propagation.MANDATORY` enforcement, Kafka relay to `PUBLISHED`, and retry-to-`FAILED` handling.

---

## 4. Examples & Payloads

### Request Upload URL (`POST /api/v1/workspaces/{workspaceId}/documents/upload-url`)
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
  "queryText": "How does Kafka partitioning work?",
  "queryEmbedding": [0.012, -0.044, "... (768 values)"],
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
      "content": "Kafka guarantees message ordering only within a single partition...",
      "score": 0.89
    }
  ]
}
```

---

## 5. Error Handling & Edge Cases

| Scenario | Handling |
|---|---|
| Unsupported extension or size > `20MB` | `InvalidRequestException` → HTTP `400 Bad Request` (`ProblemDetail`). |
| Confirming before uploading to MinIO | `MinioStorageService.statObject()` throws `InvalidRequestException` → HTTP `400 Bad Request`. |
| Calling `/confirm` twice on the same document | `Document.markPending()` rejects non-`UPLOADING` state (`IllegalStateException` → HTTP `400`). |
| Workspace not found or belongs to another owner | `ResourceNotFoundException` → HTTP `404 Not Found` (prevents workspace ID enumeration). |
| Wrong `queryEmbedding` dimension (!= `768`) | `SearchService` throws `InvalidRequestException` → HTTP `400 Bad Request`. |
| Kafka broker temporarily unreachable during `/confirm` | Resolved via **Transactional Outbox**: `Document(PENDING)` and `outbox_events(PENDING)` commit atomically; `OutboxRelayWorker` retries up to `max-retries` (`5`) before marking the outbox row `FAILED`. |
| Multiple `knowledge-api` replicas polling `outbox_events` concurrently | `OutboxEventRepository.findPendingBatchForUpdate()` uses PostgreSQL `FOR UPDATE SKIP LOCKED` so concurrent pods never claim the same pending row. |

---

## 6. Conventions & Evolution Notes
- **Environment Configuration:** `application.yaml` imports root `.env` automatically via `spring.config.import`. Key variables (see `.env.example`): `KNOWLEDGE_DB_HOST`, `KNOWLEDGE_DB_PORT`, `KNOWLEDGE_DB_NAME`, `KNOWLEDGE_DB_USER`, `KNOWLEDGE_DB_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS`, `MINIO_ENDPOINT`, `MINIO_ROOT_USER`, `MINIO_ROOT_PASSWORD`, `MINIO_BUCKET`.
- **Phase 3 Planned Upgrades:**
  - Integrate with `api-gateway` JWT verification (replacing dev `X-Owner-Id` fallback with `sub` claim).
  - Add Micrometer custom metrics (`rag_retrieval_duration_seconds`) and OpenTelemetry tracing.
