> **Language:** [English](../en/document-processor.md) | [Tiếng Việt](../vi/document-processor.md)

# Document Processor (`services/document-processor`)

> **Summary:** Pure background Kafka worker that downloads uploaded files from MinIO, parses text page-by-page, chunks content with overlap, generates 768-dimensional embeddings via Gemini, and persists vectors into `pgvector`.  
> **Scope:** `services/document-processor` (`com.tuandatswe.memora.processor`) · **Phase:** `Phase 1–3`

---

## 1. Overview & Design Principles
- **Problem Solved:** Isolates CPU/I/O-heavy document parsing (Apache PDFBox) and slow external Embedding API calls from online HTTP services (`knowledge-api`, `chat-service`), enabling independent horizontal scaling via Kafka consumer groups and Kubernetes HPA.
- **Data Ownership & Boundaries:**
  - **Shared Bounded Context:** Writes `document_chunks` and updates `documents.status = 'INDEXING'` in `Knowledge DB` using `JdbcTemplate` (does **not** run Flyway migrations; schema is owned solely by `knowledge-api`).
  - **Pure Worker:** Does **not** include `spring-boot-starter-webmvc` and never serves user-facing HTTP traffic; only uses `spring-boot-starter-restclient` for outbound Gemini API calls.
- **Architectural Rules:**
  - **Port & Adapter (Hybrid AI):** Business logic depends only on `EmbeddingProvider` so Phase 3 can add `OllamaEmbeddingProvider` via configuration without touching `DocumentIndexingService`.
  - **Same Embedding Space:** Must use the exact same embedding model (`gemini-embedding-001`) and dimensionality (`768`) as `chat-service`.
  - **Short DB Transactions:** `@Transactional` is placed strictly on `DocumentChunkRepository.saveAllChunks()`—never wrapping MinIO downloads or Gemini HTTP calls—to avoid exhausting HikariCP connections.

---

## 2. Architecture & Flow

```mermaid
flowchart LR
    KafkaIn[("Kafka\ndocument.uploaded")] --> Listener["DocumentUploadedListener\n(indexing-worker-group)"]
    Listener --> Svc["DocumentIndexingService"]
    Svc -->|"1. Mark INDEXING"| KDB[("Knowledge DB\npgvector")]
    Svc -->|"2. Download bytes"| MinIO[("MinIO")]
    Svc -->|"3. Parse PDF/MD/TXT"| Parser["DocumentParser\n(PDFBox 3)"]
    Parser --> Chunker["TextChunker\n(1800 chars, 270 overlap)"]
    Chunker --> Embed["GeminiEmbeddingProvider\n(batchEmbedContents, 768d)"]
    Embed -->|"4. Batch insert\nON CONFLICT DO NOTHING"| KDB
    Svc -->|"5. Publish READY"| KafkaOut[("Kafka\ndocument.processed")]
    Listener -.->|"Transient error\n(2s -> 8s -> 30s)"| Retry[("Kafka Retry Topics")]
    Listener -.->|"NonRetryable / Exhausted"| DLT[("Kafka DLT\ndocument.uploaded.dlt")]
    DLT -->|"@DltHandler\nPublish FAILED"| KafkaOut
```

---

## 3. Core Components & Contracts

### 3.1. Kafka Integration

| Direction | Topic | Consumer Group / Partition Key | Payload |
|---|---|---|---|
| Consume | `document.uploaded` | Group: `indexing-worker-group` | `EventEnvelope<DocumentUploadedPayload>` |
| Consume | `document.deleted` | Group: `indexing-worker-group` | `EventEnvelope<DocumentDeletedPayload>` |
| Produce | `document.processed` | Partition Key: `workspaceId` | `EventEnvelope<DocumentProcessedPayload>` (`READY` or `FAILED`) |

### 3.2. Package & Class Structure (`com.tuandatswe.memora.processor`)

| Package | Key Classes | Responsibility |
|---|---|---|
| `config` | `ProcessorConfig`, `MinioProperties`, `ChunkingProperties`, `GeminiProperties`, `OllamaProperties` | Top-level `@ConfigurationProperties` records, `MinioClient` bean, and cloned `geminiRestClient` / `ollamaRestClient` beans. |
| `storage` | `MinioDownloadService` | Downloads raw file bytes and removes objects (`removeObject`) from MinIO using `storageKey` (Claim Check pattern). |
| `parsing` | `DocumentParser`, `PageContent` | Extracts PDF text page-by-page (1-based `pageNumber`) via Apache PDFBox 3 (`Loader.loadPDF`); reads `.md`/`.txt` as UTF-8 (`pageNumber = null`). |
| `chunking` | `TextChunker`, `TextChunk` | Normalizes whitespace and splits pages into overlapping chunks (`chunkSizeChars = 1800`, `overlapChars = 270`), preferring `\n\n`, `\n`, then space boundaries. |
| `embedding` | `EmbeddingProvider`, `GeminiEmbeddingProvider`, `OllamaEmbeddingProvider` | Hybrid AI adapters selected via `memora.ai.embedding-provider` (`gemini` default or `ollama`, falling back to `memora.ai.provider` / `MEMORA_AI_PROVIDER`). Gemini calls `batchEmbedContents` (768d); Ollama calls `/api/embed` (`nomic-embed-text`, 768d). |
| `indexing` | `DocumentUploadedListener`, `DocumentIndexingService`, `DocumentDeletedListener`, `DocumentDeletionService`, `DocumentChunkRepository`, `NonRetryableIndexingException` | Consumes `document.uploaded` and `document.deleted` with `@RetryableTopic` + `@DltHandler`, manages vector batch inserts and async chunk + MinIO cleanup, and publishes `document.processed`. |

### 3.3. Automated Tests
- `DocumentParserTest`: Unit tests verifying UTF-8 plain text/Markdown parsing and multi-page PDF text extraction with accurate `pageNumber`.
- `TextChunkerTest`: Unit tests verifying overlap calculation, boundary-aware splitting, and page preservation.
- `DocumentIndexingServiceTest`: Unit tests verifying non-retryable classification (corrupt PDF, empty text), transient error propagation for Kafka retry, `READY` event publishing, and `FAILED` error truncation.
- `DocumentUploadedListenerTest`: Unit tests verifying `@RetryableTopic` exclusions (`.dlt` suffix, `NonRetryableIndexingException`, `JacksonException`) and `@DltHandler` failure publishing & malformed-JSON safety.
- `DocumentDeletionServiceTest`: Unit tests verifying chunks are deleted in DB before removing the MinIO object, and blank `storageKey` handling.
- `OllamaEmbeddingProviderTest`: Unit tests verifying Ollama `/api/embed` batch JSON mapping and `@ConditionalOnProperty(name = "memora.ai.embedding-provider", havingValue = "ollama")`.
- `DocumentChunkRepositoryIntegrationTest`: Testcontainers (`pgvector/pgvector:pg16`) integration test verifying vector batch inserts and `ON CONFLICT (document_id, document_version, chunk_index) DO NOTHING` idempotency.

---

## 4. Examples & Payloads

### Gemini Batch Embedding Request (`POST /v1beta/models/{model}:batchEmbedContents`)
```json
{
  "requests": [
    {
      "model": "models/gemini-embedding-001",
      "content": {
        "parts": [{ "text": "Kafka guarantees ordering only within a single partition..." }]
      },
      "taskType": "RETRIEVAL_DOCUMENT",
      "outputDimensionality": 768
    }
  ]
}
```

### Published Result Event (`document.processed`)
```json
{
  "eventId": "4f8c1e20-...",
  "eventType": "DOCUMENT_PROCESSED",
  "schemaVersion": 1,
  "occurredAt": "2026-12-08T10:20:05Z",
  "payload": {
    "documentId": "a12b34c5-1111-2222-3333-444455556666",
    "workspaceId": "f98e76d5-aaaa-bbbb-cccc-ddddeeeeffff",
    "documentVersion": 1,
    "status": "READY",
    "chunkCount": 18,
    "embeddingModel": "gemini-embedding-001",
    "errorMessage": null
  }
}
```

---

## 5. Error Handling & Edge Cases

| Scenario | Handling |
|---|---|
| Duplicate `document.uploaded` delivery (*at-least-once*) | `INSERT ... ON CONFLICT (document_id, document_version, chunk_index) DO NOTHING` prevents duplicate rows or constraint errors. |
| Empty or scanned PDF with no extractable text | Throws `NonRetryableIndexingException` → skips retry topics, routes directly to `document.uploaded.dlt`, and `@DltHandler` emits `status = FAILED`. |
| Corrupted / password-protected PDF or malformed JSON | `DocumentParser` failure wrapped as `NonRetryableIndexingException` (and `JacksonException`) is excluded from retries → routed directly to `document.uploaded.dlt`, emitting `status = FAILED` (truncated to 500 chars) if payload is readable. |
| Transient `429` / network / MinIO errors | Propagated out of `DocumentIndexingService.process()` → `@RetryableTopic` retries asynchronously (`attempts = 4`, backoff `2s → 8s → 30s`) without blocking the main partition; if all retries fail, `@DltHandler` emits `status = FAILED`. |
| Missing `GEMINI_API_KEY` | Fails fast with `IllegalStateException("GEMINI_API_KEY is not configured")`. |

---

## 6. Conventions & Evolution Notes
- **Environment Configuration:** `application.yaml` imports root `.env` automatically via `spring.config.import`. Key variables (see `.env.example`): `KNOWLEDGE_DB_*`, `KAFKA_BOOTSTRAP_SERVERS`, `MINIO_*`, `MEMORA_EMBEDDING_PROVIDER` (`gemini` | `ollama`, legacy fallback: `MEMORA_AI_PROVIDER`), `GEMINI_API_KEY`, `GEMINI_EMBEDDING_MODEL`, `OLLAMA_BASE_URL`, `OLLAMA_EMBEDDING_MODEL`.
- **Phase 4 Planned Upgrades:**
  - Add Micrometer custom metrics (`rag_documents_processed_total`, `rag_indexing_duration_seconds`), OpenTelemetry tracing, and Kubernetes HPA deployment.
