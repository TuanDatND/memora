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

## Kết quả Benchmark thực tế (trên cụm Kubernetes local)

Đo trực tiếp trên Docker Desktop Kubernetes (~7.5 GB RAM, chạy đồng thời 4 microservices, PostgreSQL + `pgvector`, Kafka, Redis, MinIO, NGINX Ingress, Prometheus, Grafana và Zipkin):

| Chỉ số | Kết quả đo thực tế | Chi tiết kỹ thuật |
| :--- | :--- | :--- |
| **Async Document Indexing** | **9.44 s** (267 chunks) | PDF 1.89 MB (~260 trang) qua MinIO presigned PUT → Transactional Outbox → Kafka → PDFBox + Ollama `embeddinggemma` + `pgvector` |
| **Hybrid Search Latency** | **~61 ms** (`60.8 ms` warm avg) | `pgvector` HNSW + PostgreSQL GIN full-text + RRF (`/internal/v1/workspaces/{id}/search`) |
| **Redis Q&A Cache** | **1,528 ms → 9 ms (giảm 99.4%)** | Nhanh hơn ~170× khi lặp câu hỏi, hỗ trợ O(1) workspace-version invalidation |
| **Load Test (`k6`, 25 VUs / 60s)** | **35.1 req/s · 285 ms p95 · 0% lỗi** | 2,248 requests qua NGINX Ingress → `api-gateway` → các service (`p50 = 60.0 ms`, `avg = 102.3 ms`) |
| **Redis Rate Limiting (60 RPM)** | **60 × `200 OK` / 20 × `429`** | Chặn chính xác bằng sliding-window trên 80 request liên tiếp qua 2 replica `api-gateway` |

### Ảnh Giám sát & Distributed Tracing thực tế (Grafana + Zipkin)

![Memora Grafana Dashboard](docs/images/grafana-dashboard.jpg)

![Memora Zipkin Distributed Trace](docs/images/zipkin-trace.png)

---

## Triển khai Kubernetes & Observability chuẩn Production

```bash
# 1. Build 4 Docker images
docker build -f services/api-gateway/Dockerfile -t memora/api-gateway:local .
docker build -f services/knowledge-api/Dockerfile -t memora/knowledge-api:local .
docker build -f services/chat-service/Dockerfile -t memora/chat-service:local .
docker build -f services/document-processor/Dockerfile -t memora/document-processor:local .

# 2. Triển khai hệ thống cốt lõi (StatefulSets, Microservices, HPA, NGINX Ingress)
kubectl apply -k deploy/k8s/

# 3. Cài Prometheus Operator + Grafana (Helm) và đăng ký ServiceMonitor + Zipkin
helm upgrade --install monitoring prometheus-community/kube-prometheus-stack \
  -n monitoring --create-namespace -f deploy/k8s/monitoring-values.yaml
kubectl apply -f deploy/k8s/50-observability.yaml
```

Tên miền Ingress local (thêm `127.0.0.1 memora.local grafana.memora.local zipkin.memora.local` vào file `hosts`):
- **API Gateway**: `http://memora.local/api/v1`
- **Grafana**: `http://grafana.memora.local` (`admin` / `admin`, import `deploy/observability/grafana/dashboards/memora-rag-overview.json`)
- **Zipkin Tracing**: `http://zipkin.memora.local`

---

## Giới hạn hiện tại & Hướng mở rộng

- **Kafka Partitioning**: Cụm local dùng 1 broker / 1 partition; lên production cần cấu hình `partitions >= HPA maxReplicas` trên cụm 3 brokers.
- **Semantic Caching**: Redis Q&A cache hiện dùng SHA-256 trên câu hỏi đã chuẩn hóa (exact match); có thể nâng cấp sang semantic caching theo cosine similarity để tăng tỷ lệ hit cho câu hỏi đồng nghĩa.
- **Multi-Turn Memory & Auth**: Hiện chạy single-turn RAG và tắt auth (`GATEWAY_AUTH_ENABLED=false`) cho dev; bản production bật xác thực Keycloak JWT và đưa lịch sử hội thoại vào prompt.
- **Mở rộng Database**: Có thể thêm Read Replica + PgBouncer hoặc tách sang Vector DB chuyên dụng (Qdrant/Milvus) khi vượt hàng triệu chunks.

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
