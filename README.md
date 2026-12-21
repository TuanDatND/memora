# Memora — Distributed RAG Knowledge Workspace

**English** | [Tiếng Việt](README.vi.md)

A NotebookLM-inspired **Retrieval-Augmented Generation (RAG)** platform built with an event-driven **Java 25 / Spring Boot 4** microservices architecture and a **React 19 + TypeScript** studio interface.

Upload PDF, Markdown, or plain-text documents into isolated workspaces, ask grounded questions with **real-time SSE token streaming**, and inspect **exact source passages & original document pages**.

---

## Highlights

- **Event-Driven Ingestion Pipeline**: Direct-to-MinIO presigned uploads → Transactional Outbox → Apache Kafka → Async PDF/MD/TXT parsing, chunking, embedding, and indexing into `pgvector`.
- **Hybrid Search (Vector + Full-Text + RRF)**: Combines semantic similarity (`pgvector` HNSW) with keyword search (PostgreSQL GIN full-text) merged via Reciprocal Rank Fusion (RRF).
- **Real-Time Streaming Chat & Grounded Citations**: SSE token streaming through API Gateway, Redis Q&A caching with O(1) workspace-version invalidation, Resilience4j circuit breaker + extractive fallback, interactive full-passage citation modal, and direct original-file viewing (`#page=N`).
- **Pluggable AI Providers**: Independently configure **Google Gemini** (`gemini-2.5-flash` / `gemini-embedding-001`) or local **Ollama** (`llama3.2` / `nomic-embed-text`) for chat and embeddings.
- **Production-Grade Operations**: Redis sliding-window rate limiting, Prometheus + Grafana observability stack, k6 load testing scripts, and Kubernetes manifests.

---

## Architecture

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

### Modules

| Module | Port | Responsibility |
| :--- | :---: | :--- |
| `services/api-gateway` | `8080` | Edge routing, SSE pass-through proxy, Redis rate limiting, optional JWT/Keycloak auth |
| `services/knowledge-api` | `8081` | Workspace & document lifecycle, MinIO presigned upload/view URLs, Outbox relay, Hybrid Search |
| `services/chat-service` | `8082` | Conversations, RAG orchestration, SSE streaming, Redis Q&A cache, Resilience4j fallback |
| `services/document-processor` | `8083` | Kafka consumer for document indexing & deletion, Apache PDFBox parsing, chunking, embeddings |
| `libs/common-events` | — | Shared Kafka event schemas (`DocumentUploaded`, `DocumentProcessed`, `DocumentDeleted`) |
| `frontend` | `5173` | 3-column Notebook Studio UI (Workspaces/Sources, Streaming Chat, Interactive Citations) |

---

## Tech Stack

- **Backend**: Java 25, Spring Boot 4.2, Gradle, Spring Data JPA, Flyway, Resilience4j
- **Data & Messaging**: PostgreSQL 16 + `pgvector` (HNSW + GIN), Apache Kafka 3.9 (KRaft), Redis 7, MinIO (S3-compatible)
- **AI**: Google Gemini API / Local Ollama
- **Frontend**: React 19, TypeScript, Vite 6, Tailwind CSS v4, Radix UI, `react-markdown`
- **DevOps & Observability**: Docker Compose, Kubernetes (`deploy/k8s`), Prometheus, Grafana, Kafka UI

---

## Quick Start (Local Development)

### Prerequisites
- **JDK 25**
- **Node.js 20+**
- **Docker & Docker Compose**
- A **Gemini API key** (or local **Ollama** running on `http://localhost:11434`)

### 1. Configure Environment
```bash
cp .env.example .env
# Edit .env and set GEMINI_API_KEY (or switch MEMORA_*_PROVIDER to ollama)
```

### 2. Start Infrastructure
```bash
docker compose up -d
```
Useful local consoles:
- **MinIO Console**: `http://localhost:9001`
- **Kafka UI**: `http://localhost:8090`

### 3. Run Microservices
Start each service in its own terminal (or via IntelliJ IDEA):
```bash
./gradlew :services:knowledge-api:bootRun
./gradlew :services:document-processor:bootRun
./gradlew :services:chat-service:bootRun
./gradlew :services:api-gateway:bootRun
```

### 4. Run Frontend
```bash
cd frontend
npm install
npm run dev
```
Open `http://localhost:5173` in your browser.

---

## Testing & Verification

```bash
# Run all backend unit & integration tests
./gradlew test

# Type-check and build frontend
cd frontend && npm run build
```

---

## Documentation

Detailed service design and deployment guides are available in both English and Vietnamese:

| Topic | English | Tiếng Việt |
| :--- | :--- | :--- |
| API Gateway | [docs/en/api-gateway.md](docs/en/api-gateway.md) | [docs/vi/api-gateway.md](docs/vi/api-gateway.md) |
| Knowledge API | [docs/en/knowledge-api.md](docs/en/knowledge-api.md) | [docs/vi/knowledge-api.md](docs/vi/knowledge-api.md) |
| Document Processor | [docs/en/document-processor.md](docs/en/document-processor.md) | [docs/vi/document-processor.md](docs/vi/document-processor.md) |
| Chat Service | [docs/en/chat-service.md](docs/en/chat-service.md) | [docs/vi/chat-service.md](docs/vi/chat-service.md) |
| Common Events | [docs/en/common-events.md](docs/en/common-events.md) | [docs/vi/common-events.md](docs/vi/common-events.md) |
| Containerization | [docs/en/containerization.md](docs/en/containerization.md) | [docs/vi/containerization.md](docs/vi/containerization.md) |
| Kubernetes | [docs/en/kubernetes.md](docs/en/kubernetes.md) | [docs/vi/kubernetes.md](docs/vi/kubernetes.md) |
| Observability | [docs/en/observability.md](docs/en/observability.md) | [docs/vi/observability.md](docs/vi/observability.md) |
