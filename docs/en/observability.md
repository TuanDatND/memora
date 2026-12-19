> **Language:** [English](../en/observability.md) | [Tiếng Việt](../vi/observability.md)

# Observability (`Prometheus`, `Grafana`, `OpenTelemetry + Zipkin`)

> **Summary:** Unified metrics, dashboards, and distributed tracing stack across all four `memora` microservices (`api-gateway`, `knowledge-api`, `chat-service`, `document-processor`).  
> **Scope:** `services/*`, `deploy/observability/`, `docker-compose.yml` · **Phase:** `Phase 4`

---

## 1. Overview & Design Principles
- **Problem Solved:** Provides end-to-end visibility into RAG latency, Q&A cache hit ratio, document indexing throughput/failures, and distributed request traces across service boundaries.
- **Three Pillars Covered:**
  - **Metrics:** Micrometer + Prometheus scraping `/actuator/prometheus` on ports `8080`, `8081`, `8082`, `8083`, visualized via auto-provisioned Grafana dashboards (`:3000`).
  - **Distributed Tracing:** `micrometer-tracing-bridge-otel` + `spring-boot-starter-zipkin` propagating W3C `traceparent` headers across `RestClient` calls and exporting spans to Zipkin (`:9411`).
  - **Correlated Logs:** Standardized `logging.pattern.level` injects `[appName, traceId, spanId]` into every log line for cross-service log correlation.

---

## 2. Architecture & Flow

```mermaid
flowchart LR
    GW["api-gateway (:8080)"] -->|"/actuator/prometheus"| Prom["Prometheus (:9090)"]
    KAPI["knowledge-api (:8081)"] -->|"/actuator/prometheus"| Prom
    Chat["chat-service (:8082)"] -->|"/actuator/prometheus"| Prom
    Proc["document-processor (:8083)"] -->|"/actuator/prometheus"| Prom
    Prom --> Grafana["Grafana (:3000)\nMemora RAG Overview"]

    GW -.->|"OTel Spans"| Zipkin["Zipkin (:9411)"]
    KAPI -.->|"OTel Spans"| Zipkin
    Chat -.->|"OTel Spans"| Zipkin
    Proc -.->|"OTel Spans"| Zipkin
```

---

## 3. Core Components & Contracts

### 3.1. Custom RAG Metrics

| Prometheus Metric Name | Micrometer Name | Type | Tags | Service |
|---|---|---|---|---|
| `rag_documents_processed_total` | `rag.documents.processed` | Counter | `status="READY\|FAILED"` | `document-processor` (`DocumentIndexingService`) |
| `rag_indexing_duration_seconds` | `rag.indexing.duration` | Timer | — | `document-processor` (`DocumentIndexingService`) |
| `rag_retrieval_duration_seconds` | `rag.retrieval.duration` | Timer | — | `knowledge-api` (`SearchService`) |
| `rag_llm_request_duration_seconds` | `rag.llm.request.duration` | Timer | `provider`, `status="success\|fallback\|circuit_open"` | `chat-service` (`ResilientAiGateway`) |
| `rag_qa_cache_requests_total` | `rag.qa.cache.requests` | Counter | `result="hit\|miss"` | `chat-service` (`ChatService`) |

### 3.2. Local Stack Endpoints (`docker-compose.yml`)

| Tool | URL | Config Path |
|---|---|---|
| Prometheus | `http://localhost:9090` | `deploy/observability/prometheus.yml` |
| Grafana | `http://localhost:3000` (`admin`/`admin`) | `deploy/observability/grafana/provisioning/` & `dashboards/memora-rag-overview.json` |
| Zipkin | `http://localhost:9411` | `ZIPKIN_ENDPOINT` (`http://localhost:9411/api/v2/spans`) |

---

## 4. Examples & Payloads

### Sample PromQL Queries (Pre-loaded in Grafana)
```promql
# Q&A Cache Hit Ratio (%)
100 * sum(rag_qa_cache_requests_total{result="hit"})
  / clamp_min(sum(rag_qa_cache_requests_total), 1)

# Average LLM Latency by Provider & Status
sum by (provider, status) (rate(rag_llm_request_duration_seconds_sum[1m]))
  / clamp_min(sum by (provider, status) (rate(rag_llm_request_duration_seconds_count[1m])), 1)
```

---

## 5. Error Handling & Edge Cases

| Scenario | Handling |
|---|---|
| Zipkin container is stopped locally | OpenTelemetry exporter drops spans asynchronously without blocking or failing business requests. |
| `document-processor` needs HTTP scraping without exposing user APIs | Includes `spring-boot-starter-webmvc` on port `8083` with zero user `@RestController`s—only Actuator endpoints (`/actuator/health`, `/actuator/prometheus`). |
| High-traffic production tracing overhead | Reduce `TRACING_SAMPLING_PROBABILITY` from `1.0` (dev) to `0.1` (10%) via environment variable / K8s ConfigMap. |

---

## 6. Conventions & Evolution Notes
- **Unit Testing Metrics:** Tests inject `SimpleMeterRegistry` to assert exact metric names and tag values without starting Prometheus.
- **Kubernetes Adaptation (Chặng 4.3):** In K8s, Prometheus targets switch from `host.docker.internal:<port>` to Kubernetes Service DNS names (`api-gateway:8080`, `knowledge-api:8081`, `chat-service:8082`, `document-processor:8083`).
