# Memora — Không gian Tri thức RAG Phân tán

[English](README.md) | **Tiếng Việt**

Nền tảng **Retrieval-Augmented Generation (RAG)** lấy cảm hứng từ NotebookLM, xây dựng theo kiến trúc microservices hướng sự kiện (**Java 25 / Spring Boot 4**) kết hợp giao diện studio (**React 19 + TypeScript**).

Tải lên tài liệu PDF, Markdown hoặc văn bản thuần vào từng workspace tách biệt, đặt câu hỏi với **streaming từng chữ thời gian thực (SSE)**, và kiểm chứng trực tiếp **đoạn trích đầy đủ lẫn trang tài liệu gốc**.

---

## Điểm nổi bật

- **Luồng nạp tài liệu hướng sự kiện (Event-Driven Ingestion)**: Upload trực tiếp lên MinIO qua presigned URL → Transactional Outbox → Apache Kafka → Xử lý bất đồng bộ (parse PDF/MD/TXT, chunking, tạo embedding và đánh chỉ mục vào `pgvector`).
- **Tìm kiếm lai (Hybrid Search — Vector + Full-Text + RRF)**: Kết hợp tìm kiếm ngữ nghĩa (`pgvector` HNSW) và tìm kiếm từ khóa (PostgreSQL GIN full-text), trộn xếp hạng bằng Reciprocal Rank Fusion (RRF).
- **Chat Streaming & Trích dẫn có kiểm chứng**: Stream token theo thời gian thực qua API Gateway (SSE), cache Q&A trên Redis kèm cơ chế invalidate O(1) theo version của workspace, chống lỗi bằng Resilience4j circuit breaker + extractive fallback, modal xem full đoạn trích và mở file gốc tới đúng trang (`#page=N`).
- **Linh hoạt AI Provider**: Cấu hình độc lập **Google Gemini** (`gemini-2.5-flash` / `gemini-embedding-001`) hoặc **Ollama** chạy local (`llama3.2` / `nomic-embed-text`) cho phần chat và embedding.
- **Sẵn sàng vận hành**: Giới hạn lưu lượng (sliding-window rate limiting) bằng Redis, giám sát với Prometheus + Grafana, kịch bản load test k6 và cấu hình triển khai Kubernetes.

---

## Kiến trúc hệ thống

```text
React 19 Studio (:5173)
        │
        ▼
  api-gateway (:8080)  ──── Redis (:6379) [Rate Limiting]
     ├──► knowledge-api (:8081)
     │       ├── PostgreSQL + pgvector (:5432) [Workspaces, Docs, Chunks, Outbox]
     │       ├── MinIO (:9000)                 [Presigned PUT/GET Object Storage]
     │       └── Kafka (:9092) ──► document-processor (:8083) [Parse, Chunk, Embed]
     └──► chat-service (:8082)
             ├── PostgreSQL (:5433)            [Conversations, Messages, Citations]
             ├── Redis (:6379)                 [Q&A Cache]
             ├── knowledge-api                 [Internal Hybrid Search]
             └── Gemini / Ollama               [Query Embedding & Streaming LLM]
```

### Các module chính

| Module | Port | Nhiệm vụ |
| :--- | :---: | :--- |
| `services/api-gateway` | `8080` | Điều tuyến request, proxy SSE pass-through, rate limit bằng Redis, hỗ trợ xác thực JWT/Keycloak |
| `services/knowledge-api` | `8081` | Quản lý workspace & tài liệu, cấp MinIO presigned upload/view URL, Outbox relay, Hybrid Search |
| `services/chat-service` | `8082` | Quản lý hội thoại, điều phối RAG, SSE streaming, Redis Q&A cache, Resilience4j fallback |
| `services/document-processor` | `8083` | Kafka consumer xử lý index & xóa tài liệu, parse PDF bằng Apache PDFBox, chunking, tạo embedding |
| `libs/common-events` | — | Schema sự kiện Kafka dùng chung (`DocumentUploaded`, `DocumentProcessed`, `DocumentDeleted`) |
| `frontend` | `5173` | Giao diện Studio 3 cột (Workspaces/Tài liệu, Chat Streaming, Trích dẫn tương tác) |

---

## Công nghệ sử dụng

- **Backend**: Java 25, Spring Boot 4.2, Gradle, Spring Data JPA, Flyway, Resilience4j
- **Dữ liệu & Messaging**: PostgreSQL 16 + `pgvector` (HNSW + GIN), Apache Kafka 3.9 (KRaft), Redis 7, MinIO (tương thích S3)
- **AI**: Google Gemini API / Ollama local
- **Frontend**: React 19, TypeScript, Vite 6, Tailwind CSS v4, Radix UI, `react-markdown`
- **DevOps & Giám sát**: Docker Compose, Kubernetes (`deploy/k8s`), Prometheus, Grafana, Kafka UI

---

## Chạy nhanh trên máy local

### Yêu cầu môi trường
- **JDK 25**
- **Node.js 20+**
- **Docker & Docker Compose**
- **Gemini API key** (hoặc **Ollama** chạy local tại `http://localhost:11434`)

### 1. Cấu hình biến môi trường
```bash
cp .env.example .env
# Mở .env và điền GEMINI_API_KEY (hoặc đổi MEMORA_*_PROVIDER sang ollama)
```

### 2. Khởi chạy hạ tầng
```bash
docker compose up -d
```
Các trang quản trị local:
- **MinIO Console**: `http://localhost:9001`
- **Kafka UI**: `http://localhost:8090`

### 3. Khởi chạy các Microservices
Chạy từng service ở các terminal riêng (hoặc chạy trực tiếp trong IntelliJ IDEA):
```bash
./gradlew :services:knowledge-api:bootRun
./gradlew :services:document-processor:bootRun
./gradlew :services:chat-service:bootRun
./gradlew :services:api-gateway:bootRun
```

### 4. Khởi chạy Frontend
```bash
cd frontend
npm install
npm run dev
```
Mở trình duyệt tại `http://localhost:5173`.

---

## Kiểm thử & Build

```bash
# Chạy toàn bộ unit & integration test của backend
./gradlew test

# Kiểm tra TypeScript và build frontend
cd frontend && npm run build
```

---

## Tài liệu chi tiết

Tài liệu thiết kế từng service và hướng dẫn triển khai có đủ cả tiếng Anh và tiếng Việt:

| Chủ đề | Tiếng Việt | English |
| :--- | :--- | :--- |
| API Gateway | [docs/vi/api-gateway.md](docs/vi/api-gateway.md) | [docs/en/api-gateway.md](docs/en/api-gateway.md) |
| Knowledge API | [docs/vi/knowledge-api.md](docs/vi/knowledge-api.md) | [docs/en/knowledge-api.md](docs/en/knowledge-api.md) |
| Document Processor | [docs/vi/document-processor.md](docs/vi/document-processor.md) | [docs/en/document-processor.md](docs/en/document-processor.md) |
| Chat Service | [docs/vi/chat-service.md](docs/vi/chat-service.md) | [docs/en/chat-service.md](docs/en/chat-service.md) |
| Common Events | [docs/vi/common-events.md](docs/vi/common-events.md) | [docs/en/common-events.md](docs/en/common-events.md) |
| Containerization | [docs/vi/containerization.md](docs/vi/containerization.md) | [docs/en/containerization.md](docs/en/containerization.md) |
| Kubernetes | [docs/vi/kubernetes.md](docs/vi/kubernetes.md) | [docs/en/kubernetes.md](docs/en/kubernetes.md) |
| Observability | [docs/vi/observability.md](docs/vi/observability.md) | [docs/en/observability.md](docs/en/observability.md) |
