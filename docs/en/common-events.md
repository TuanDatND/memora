> **Language:** [English](../en/common-events.md) | [Tiếng Việt](../vi/common-events.md)

# Kafka Event Contracts (`libs/common-events`)

> **Summary:** A pure Java library containing shared Event DTOs and Kafka topic name constants used for asynchronous communication across `memora` microservices.  
> **Scope:** `libs/common-events` (`com.tuandatswe.memora.events`) · **Phase:** `Phase 1`

---

## 1. Overview & Design Principles
- **Problem Solved:** Standardizes event schemas and Kafka topic names across `knowledge-api`, `document-processor`, and `chat-service`, catching contract mismatches at compile time.
- **Ownership Boundary:** Built with the `java-library` plugin (not a Spring Boot app), containing **only immutable records/DTOs and constants**.
- **Architectural Rule:** Never place DB entities, Spring beans, or business logic inside `libs/common-events` to prevent tight coupling between services.

---

## 2. Architecture & Flow

```mermaid
flowchart LR
    KAPI["knowledge-api"] -->|"document.uploaded\n(key: documentId)"| Kafka[("Apache Kafka")]
    Kafka -->|"indexing-worker-group"| Proc["document-processor"]
    Proc -->|"document.processed\n(key: workspaceId)"| Kafka
    Kafka -->|"knowledge-status-group"| KAPI
    Kafka -->|"chat-cache-group"| Chat["chat-service"]
```

---

## 3. Core Components & Contracts

### 3.1. Kafka Topics (`KafkaTopics`)
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/KafkaTopics.java`

| Constant | Topic Name | Partition Key | Producer | Consumer Group(s) |
|---|---|---|---|---|
| `DOCUMENT_UPLOADED` | `document.uploaded` | `documentId` | `knowledge-api` | `indexing-worker-group` (`document-processor`) |
| `DOCUMENT_PROCESSED` | `document.processed` | `workspaceId` | `document-processor` | `knowledge-status-group` (`knowledge-api`), `chat-cache-group` (`chat-service`) |
| `DOCUMENT_DELETED` | `document.deleted` | `documentId` | `knowledge-api` | `indexing-worker-group`, `chat-cache-group` |

### 3.2. Standard Envelope (`EventEnvelope<T>`)
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/EventEnvelope.java`

| Field | Type | Purpose |
|---|---|---|
| `eventId` | `UUID` | Unique event identifier — used for **Idempotent Consumers** and log tracing. |
| `eventType` | `String` | Event type name (e.g., `DOCUMENT_UPLOADED`, `DOCUMENT_PROCESSED`). |
| `schemaVersion` | `int` | Event schema version (defaults to `CURRENT_SCHEMA_VERSION = 1`). |
| `occurredAt` | `Instant` | UTC timestamp when the event occurred. |
| `payload` | `T` | Domain-specific payload for each event type. |

### 3.3. `DocumentUploadedPayload`
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/DocumentUploadedPayload.java` (`EVENT_TYPE = "DOCUMENT_UPLOADED"`)

| Field | Type | Description |
|---|---|---|
| `documentId` | `UUID` | Document ID in `Knowledge DB`. |
| `workspaceId` | `UUID` | Owning workspace ID. |
| `documentVersion` | `long` | Document version (combined with `documentId` and `chunkIndex` to prevent duplicate chunks on retry). |
| `storageKey` | `String` | Object key in MinIO (e.g., `ws-01/doc-01/file.pdf`). |
| `contentType` | `String` | File MIME type (`application/pdf`, `text/markdown`, `text/plain`). |
| `fileName` | `String` | Original file name used in citations and logs. |

### 3.4. `DocumentProcessedPayload`
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/DocumentProcessedPayload.java` (`EVENT_TYPE = "DOCUMENT_PROCESSED"`)

| Field | Type | Description |
|---|---|---|
| `documentId` | `UUID` | Processed document ID. |
| `workspaceId` | `UUID` | Workspace ID (used as Partition Key and Redis cache invalidation key). |
| `documentVersion` | `long` | Document version to prevent stale updates from overwriting newer state. |
| `status` | `String` | `STATUS_READY` (`"READY"`) or `STATUS_FAILED` (`"FAILED"`). |
| `chunkCount` | `int` | Number of indexed chunks (`0` on failure). |
| `embeddingModel` | `String` | Embedding model identifier used (`null` on failure). |
| `errorMessage` | `String` | Human-readable failure reason (`null` on success). |

### 3.5. `DocumentDeletedPayload`
File: `libs/common-events/src/main/java/com/tuandatswe/memora/events/DocumentDeletedPayload.java` (`EVENT_TYPE = "DOCUMENT_DELETED"`)

| Field | Type | Description |
|---|---|---|
| `documentId` | `UUID` | ID of the document requested for deletion. |
| `workspaceId` | `UUID` | Owning workspace ID (used by `chat-service` in Phase 3 for cache invalidation). |
| `storageKey` | `String` | MinIO object key to remove asynchronously. |

---

## 4. Examples & Payloads

### Creating Events via Factory Methods
```java
// Publish upload event
EventEnvelope<DocumentUploadedPayload> uploadedEvent = EventEnvelope.of(
        DocumentUploadedPayload.EVENT_TYPE,
        new DocumentUploadedPayload(docId, wsId, 1L, storageKey, "application/pdf", "guide.pdf")
);

// Report success or failure
DocumentProcessedPayload ok = DocumentProcessedPayload.ready(docId, wsId, 1L, 42, "text-embedding-004");
DocumentProcessedPayload err = DocumentProcessedPayload.failed(docId, wsId, 1L, "Encrypted PDF is not supported");
```

### Sample Kafka JSON (`document.uploaded`)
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

## 5. Error Handling & Edge Cases

| Scenario | Handling |
|---|---|
| Duplicate Kafka delivery (*at-least-once*) | Consumers enforce idempotency using `eventId` (`processed_events` table) and `(documentId, documentVersion, chunkIndex)`. |
| Corrupt, encrypted, or empty PDF | `document-processor` emits `DocumentProcessedPayload.failed(...)` so `knowledge-api` marks `status = FAILED` with a clear `errorMessage`. |
| Mixed old and new events during rollout | Consumers inspect `schemaVersion` to maintain backward compatibility. |

---

## 6. Conventions & Evolution Notes
- **Service Integration:** Add `implementation(project(":libs:common-events"))` to each service's `build.gradle.kts`.
- **Schema Evolution:** Prefer additive, backward-compatible field changes. For breaking changes, increment `schemaVersion` and handle both versions on the consumer side during migration.
