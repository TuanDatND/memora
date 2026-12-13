> **Language:** [English](../en/common-events.md) | [Tiếng Việt](../vi/common-events.md)

# Hợp đồng sự kiện Kafka (`libs/common-events`)

> **Tóm tắt:** Thư viện Java thuần chứa các Event DTO và hằng số tên Kafka Topic dùng chung để các microservice trong `memora` giao tiếp bất đồng bộ.  
> **Phạm vi:** `libs/common-events` (`com.tuandatswe.memora.events`) · **Phase:** `Phase 1`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Bài toán giải quyết:** Chuẩn hóa cấu trúc message và tên topic khi các service (`knowledge-api`, `document-processor`, `chat-service`) trao đổi sự kiện qua Apache Kafka, giúp phát hiện lệch contract ngay lúc biên dịch.
- **Ranh giới sở hữu:** Module này dùng plugin `java-library` (không phải ứng dụng Spring Boot), **chỉ chứa record/DTO và hằng số**.
- **Quy tắc bắt buộc:** Tuyệt đối không đưa Entity DB, Spring Bean hay business logic vào `libs/common-events` để tránh ràng buộc chặt (*tight coupling*) giữa các service.

---

## 2. Kiến trúc & Luồng hoạt động

```mermaid
flowchart LR
    KAPI["knowledge-api"] -->|"document.uploaded\n(key: documentId)"| Kafka[("Apache Kafka")]
    Kafka -->|"indexing-worker-group"| Proc["document-processor"]
    Proc -->|"document.processed\n(key: workspaceId)"| Kafka
    Kafka -->|"knowledge-status-group"| KAPI
    Kafka -->|"chat-cache-group"| Chat["chat-service"]
```

---

## 3. Thành phần chính & Hợp đồng

### 3.1. Danh sách Kafka Topics (`KafkaTopics`)
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/KafkaTopics.java`

| Hằng số | Tên Topic | Partition Key | Producer | Consumer Group(s) |
|---|---|---|---|---|
| `DOCUMENT_UPLOADED` | `document.uploaded` | `documentId` | `knowledge-api` | `indexing-worker-group` (`document-processor`) |
| `DOCUMENT_PROCESSED` | `document.processed` | `workspaceId` | `document-processor` | `knowledge-status-group` (`knowledge-api`), `chat-cache-group` (`chat-service`) |
| `DOCUMENT_DELETED` | `document.deleted` | `documentId` | `knowledge-api` | `indexing-worker-group`, `chat-cache-group` |

### 3.2. Phong bì chuẩn (`EventEnvelope<T>`)
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/EventEnvelope.java`

| Trường | Kiểu | Vai trò |
|---|---|---|
| `eventId` | `UUID` | Mã định danh duy nhất của event — dùng cho **Idempotent Consumer** và trace log. |
| `eventType` | `String` | Tên loại sự kiện (vd: `DOCUMENT_UPLOADED`, `DOCUMENT_PROCESSED`). |
| `schemaVersion` | `int` | Phiên bản cấu trúc event (mặc định `CURRENT_SCHEMA_VERSION = 1`). |
| `occurredAt` | `Instant` | Thời điểm phát sinh sự kiện (UTC). |
| `payload` | `T` | Nội dung nghiệp vụ cụ thể của từng loại event. |

### 3.3. `DocumentUploadedPayload`
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/DocumentUploadedPayload.java` (`EVENT_TYPE = "DOCUMENT_UPLOADED"`)

| Trường | Kiểu | Mô tả |
|---|---|---|
| `documentId` | `UUID` | ID tài liệu trong `Knowledge DB`. |
| `workspaceId` | `UUID` | ID workspace sở hữu tài liệu. |
| `documentVersion` | `long` | Phiên bản tài liệu (kết hợp `documentId` và `chunkIndex` chống ghi trùng chunk). |
| `storageKey` | `String` | Đường dẫn object trên MinIO (vd: `ws-01/doc-01/file.pdf`). |
| `contentType` | `String` | Loại file (`application/pdf`, `text/markdown`, `text/plain`). |
| `fileName` | `String` | Tên file gốc dùng cho trích dẫn (citations) và log. |

### 3.4. `DocumentProcessedPayload`
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/DocumentProcessedPayload.java` (`EVENT_TYPE = "DOCUMENT_PROCESSED"`)

| Trường | Kiểu | Mô tả |
|---|---|---|
| `documentId` | `UUID` | ID tài liệu đã xử lý. |
| `workspaceId` | `UUID` | ID workspace (dùng làm Partition Key và khóa xóa cache Redis). |
| `documentVersion` | `long` | Phiên bản tài liệu để tránh ghi đè trạng thái cũ lên mới. |
| `status` | `String` | `STATUS_READY` (`"READY"`) hoặc `STATUS_FAILED` (`"FAILED"`). |
| `chunkCount` | `int` | Tổng số chunk đã đánh chỉ mục (`0` nếu thất bại). |
| `embeddingModel` | `String` | Tên model embedding đã dùng (`null` nếu thất bại). |
| `errorMessage` | `String` | Lý do lỗi hiển thị cho người dùng (`null` nếu thành công). |

### 3.5. `DocumentDeletedPayload`
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/DocumentDeletedPayload.java` (`EVENT_TYPE = "DOCUMENT_DELETED"`)

| Trường | Kiểu | Mô tả |
|---|---|---|
| `documentId` | `UUID` | ID tài liệu yêu cầu xóa. |
| `workspaceId` | `UUID` | ID workspace sở hữu (dùng cho `chat-service` xóa cache ở Phase 3). |
| `storageKey` | `String` | Đường dẫn object trên MinIO cần xóa bất đồng bộ. |

---

## 4. Ví dụ sử dụng & Cấu trúc dữ liệu

### Khởi tạo Event bằng Factory Methods
```java
// Gửi sự kiện upload
EventEnvelope<DocumentUploadedPayload> uploadedEvent = EventEnvelope.of(
        DocumentUploadedPayload.EVENT_TYPE,
        new DocumentUploadedPayload(docId, wsId, 1L, storageKey, "application/pdf", "guide.pdf")
);

// Báo xử lý thành công / thất bại
DocumentProcessedPayload ok = DocumentProcessedPayload.ready(docId, wsId, 1L, 42, "text-embedding-004");
DocumentProcessedPayload err = DocumentProcessedPayload.failed(docId, wsId, 1L, "Encrypted PDF is not supported");
```

### Ví dụ JSON trên Kafka (`document.uploaded`)
```json
{
  "eventId": "e91a2c40-8b1f-4d1c-9e42-1f0d8a2231ab",
  "eventType": "DOCUMENT_UPLOADED",
  "schemaVersion": 1,
  "occurredAt": "2026-12-07T10:15:00Z",
  "payload": {
    "documentId": "a12b34c5-1111-2222-3333-444455556666",
    "workspaceId": "f98e76d5-aaaa-bbbb-cccc-ddddeeeeffff",
    "documentVersion": 1,
    "storageKey": "f98e76d5/a12b34c5/guide.pdf",
    "contentType": "application/pdf",
    "fileName": "guide.pdf"
  }
}
```

---

## 5. Xử lý lỗi & Các trường hợp biên

| Tình huống | Cách xử lý |
|---|---|
| Kafka giao trùng cùng 1 event (*at-least-once*) | Phía Consumer dùng `eventId` (bảng `processed_events`) và `(documentId, documentVersion, chunkIndex)` để đảm bảo Idempotent. |
| File PDF hỏng / đặt mật khẩu / không trích được chữ | `document-processor` tạo payload bằng `DocumentProcessedPayload.failed(...)` để cập nhật `status = FAILED` kèm `errorMessage` rõ ràng. |
| Event cũ và mới tồn tại song song khi nâng cấp | Phía Consumer dựa vào `schemaVersion` để xử lý tương thích ngược. |

---

## 6. Quy ước & Lưu ý nâng cấp
- **Tích hợp ở các service:** Khai báo `implementation(project(":libs:common-events"))` trong `build.gradle.kts` của từng service.
- **Tương thích ngược (*Schema Evolution*):** Ưu tiên thêm trường mới thay vì xóa hoặc đổi tên trường cũ; nếu bắt buộc thay đổi phá vỡ cấu trúc (*breaking change*), cần tăng `schemaVersion` và hỗ trợ đọc song song cả 2 version ở phía Consumer.
