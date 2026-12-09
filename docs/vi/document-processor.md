> **Language:** [English](../en/document-processor.md) | [Tiếng Việt](../vi/document-processor.md)

# Document Processor (`services/document-processor`)

> **Tóm tắt:** Pure Kafka Worker chạy nền tải file từ MinIO, trích xuất văn bản theo từng trang, cắt chunk có overlap, gọi Gemini Embedding tạo vector 768 chiều và lưu vào `pgvector`.  
> **Phạm vi:** `services/document-processor` (`com.tuandatswe.memora.processor`) · **Phase:** `Phase 1`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Bài toán giải quyết:** Tách hoàn toàn tác vụ nặng CPU/I/O (parse PDF bằng Apache PDFBox, gọi Embedding API) khỏi các dịch vụ online (`knowledge-api`, `chat-service`), giúp scale ngang độc lập bằng Kafka Consumer Group và Kubernetes HPA.
- **Ranh giới sở hữu dữ liệu:**
  - **Chung Bounded Context `Knowledge`:** Ghi `document_chunks` và cập nhật `documents.status = 'INDEXING'` vào `Knowledge DB` qua `JdbcTemplate` (**không** chạy Flyway migration; schema thuộc quyền quản lý duy nhất của `knowledge-api`).
  - **Pure Worker:** **Không** cài `spring-boot-starter-webmvc`, không nhận traffic HTTP từ người dùng; chỉ dùng `spring-boot-starter-restclient` để gọi ra Gemini API.
- **Quy tắc kiến trúc bắt buộc:**
  - **Port & Adapter (Hybrid AI):** Nghiệp vụ chỉ phụ thuộc interface `EmbeddingProvider`, sẵn sàng cắm thêm `OllamaEmbeddingProvider` ở Phase 3 mà không sửa `DocumentIndexingService`.
  - **Đồng bộ không gian vector:** Phải dùng chung model embedding (`gemini-embedding-001`) và số chiều (`768`) với `chat-service`.
  - **Transaction DB ngắn gọn:** `@Transactional` chỉ đặt trên `DocumentChunkRepository.saveAllChunks()`, tuyệt đối không bọc quanh bước tải MinIO hay gọi HTTP Gemini để tránh cạn connection pool HikariCP.

---

## 2. Kiến trúc & Luồng hoạt động

```mermaid
flowchart LR
    KafkaIn[("Kafka\ndocument.uploaded")] --> Listener["DocumentUploadedListener\n(indexing-worker-group)"]
    Listener --> Svc["DocumentIndexingService"]
    Svc -->|"1. Đổi INDEXING"| KDB[("Knowledge DB\npgvector")]
    Svc -->|"2. Tải bytes"| MinIO[("MinIO")]
    Svc -->|"3. Parse PDF/MD/TXT"| Parser["DocumentParser\n(PDFBox 3)"]
    Parser --> Chunker["TextChunker\n(1800 ký tự, overlap 270)"]
    Chunker --> Embed["GeminiEmbeddingProvider\n(batchEmbedContents, 768d)"]
    Embed -->|"4. Batch insert\nON CONFLICT DO NOTHING"| KDB
    Svc -->|"5. Bắn READY / FAILED"| KafkaOut[("Kafka\ndocument.processed")]
```

---

## 3. Thành phần chính & Hợp đồng

### 3.1. Tích hợp Kafka

| Chiều | Topic | Consumer Group / Partition Key | Payload |
|---|---|---|---|
| Consume | `document.uploaded` | Group: `indexing-worker-group` | `EventEnvelope<DocumentUploadedPayload>` |
| Produce | `document.processed` | Partition Key: `workspaceId` | `EventEnvelope<DocumentProcessedPayload>` (`READY` hoặc `FAILED`) |

### 3.2. Cấu trúc Package & Class (`com.tuandatswe.memora.processor`)

| Package | Class chính | Trách nhiệm |
|---|---|---|
| `config` | `ProcessorConfig`, `MinioProperties`, `ChunkingProperties`, `GeminiProperties` | Các record `@ConfigurationProperties` top-level, bean `MinioClient` và `geminiRestClient`. |
| `storage` | `MinioDownloadService` | Tải mảng `byte[]` file gốc từ MinIO theo `storageKey` (Claim Check pattern). |
| `parsing` | `DocumentParser`, `PageContent` | Trích xuất PDF theo từng trang (`pageNumber` từ 1) bằng Apache PDFBox 3 (`Loader.loadPDF`); đọc `.md`/`.txt` dạng UTF-8 (`pageNumber = null`). |
| `chunking` | `TextChunker`, `TextChunk` | Chuẩn hóa khoảng trắng và chia đoạn có gối đầu (`chunkSizeChars = 1800`, `overlapChars = 270`), ưu tiên ngắt ở `\n\n`, `\n`, rồi dấu cách. |
| `embedding` | `EmbeddingProvider`, `GeminiEmbeddingProvider` | Gọi `/v1beta/models/{model}:batchEmbedContents` theo lô (`batchSize = 50`) với `taskType = RETRIEVAL_DOCUMENT` và `outputDimensionality = 768`. |
| `indexing` | `DocumentUploadedListener`, `DocumentIndexingService`, `DocumentChunkRepository` | Đón event Kafka, điều phối pipeline 6 bước, ghi hàng loạt `CAST(? AS vector)` qua `JdbcTemplate`, và bắn `document.processed`. |

### 3.3. Kiểm thử tự động
- `DocumentParserTest`: Unit test kiểm tra đọc `.md`/`.txt` UTF-8 và trích xuất PDF nhiều trang đúng `pageNumber`.
- `TextChunkerTest`: Unit test kiểm tra logic overlap, ngắt ranh giới tự nhiên và bảo toàn số trang.
- `DocumentChunkRepositoryIntegrationTest`: Integration test với Testcontainers (`pgvector/pgvector:pg16`) kiểm chứng batch insert vector và tính Idempotent của `ON CONFLICT (document_id, document_version, chunk_index) DO NOTHING`.

---

## 4. Ví dụ sử dụng & Cấu trúc dữ liệu

### Request gọi Gemini Batch Embedding (`POST /v1beta/models/{model}:batchEmbedContents`)
```json
{
  "requests": [
    {
      "model": "models/gemini-embedding-001",
      "content": {
        "parts": [{ "text": "Kafka chỉ đảm bảo thứ tự message trong cùng một partition..." }]
      },
      "taskType": "RETRIEVAL_DOCUMENT",
      "outputDimensionality": 768
    }
  ]
}
```

### Event kết quả phát ra (`document.processed`)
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

## 5. Xử lý lỗi & Các trường hợp biên

| Tình huống | Cách xử lý |
|---|---|
| Kafka giao trùng `document.uploaded` (*at-least-once*) | `INSERT ... ON CONFLICT (document_id, document_version, chunk_index) DO NOTHING` chống trùng dòng và tránh lỗi unique constraint. |
| PDF rỗng hoặc file scan ảnh không trích xuất được chữ | `chunks.isEmpty()` dừng sớm trước khi gọi Gemini và bắn `DocumentProcessedPayload.failed("No extractable text found in document")`. |
| PDF hỏng / có mật khẩu hoặc lỗi hệ thống | Bắt ngoại lệ trong `DocumentIndexingService.process()`, ghi log, cắt gọn thông báo lỗi tối đa 500 ký tự và bắn `status = FAILED` lên `document.processed`. |
| Thiếu `GEMINI_API_KEY` | Fail-fast với `IllegalStateException("GEMINI_API_KEY is not configured")`. |
| Lỗi tạm thời `429` / timeout mạng từ Gemini | **Nâng cấp Phase 2:** Phân loại lỗi retryable vs non-retryable bằng `@RetryableTopic` + Dead Letter Topic (`document.uploaded.dlt`). |

---

## 6. Quy ước & Lưu ý nâng cấp
- **Cấu hình môi trường:** `application.yaml` tự nạp file `.env` ở root qua `spring.config.import`. Xem các biến mẫu trong `.env.example`: `KNOWLEDGE_DB_*`, `KAFKA_BOOTSTRAP_SERVERS`, `MINIO_*`, `GEMINI_API_KEY`, `GEMINI_EMBEDDING_MODEL`.
- **Kế hoạch nâng cấp Phase 2 & 3:**
  - Gắn `@RetryableTopic` (backoff tăng dần) + Dead Letter Topic (`document.uploaded.dlt`), tách lỗi tạm thời khỏi lỗi PDF hỏng.
  - Bổ sung consumer cho `document.deleted` để xóa `document_chunks` và xóa file gốc trên MinIO.
  - Bổ sung `OllamaEmbeddingProvider` song song `GeminiEmbeddingProvider` (Phase 3 Hybrid AI).
