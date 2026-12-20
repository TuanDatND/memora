> **Language:** [English](../en/observability.md) | [Tiếng Việt](../vi/observability.md)

# Observability (`Prometheus`, `Grafana`, `OpenTelemetry + Zipkin`)

> **Tóm tắt:** Hệ thống giám sát Metrics, Dashboard và Distributed Tracing đồng bộ cho cả 4 microservice trong `memora` (`api-gateway`, `knowledge-api`, `chat-service`, `document-processor`).  
> **Phạm vi:** `services/*`, `deploy/observability/`, `docker-compose.yml` · **Phase:** `Phase 4`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Bài toán giải quyết:** Quan sát trọn vẹn độ trễ truy xuất RAG, tỷ lệ trúng cache Q&A, tốc độ/tỷ lệ lỗi indexing tài liệu và theo vết 1 `traceId` duy nhất xuyên suốt nhiều microservice.
- **3 trụ cột Observability:**
  - **Metrics:** Micrometer + Prometheus thu thập `/actuator/prometheus` trên 4 cổng `8080`, `8081`, `8082`, `8083`, hiển thị qua Grafana auto-provisioned (`:3000`).
  - **Distributed Tracing:** `micrometer-tracing-bridge-otel` + `spring-boot-starter-zipkin` tự động truyền header W3C `traceparent` qua `RestClient` và đẩy span về Zipkin (`:9411`).
  - **Correlated Logs:** Chuẩn hóa `logging.pattern.level` in `[appName, traceId, spanId]` trên mọi dòng log để gom log xuyên service.

---

## 2. Kiến trúc & Luồng hoạt động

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

## 3. Thành phần chính & Hợp đồng

### 3.1. 5 Custom RAG Metrics

| Tên Metric trên Prometheus | Tên Micrometer | Loại | Tags | Service |
|---|---|---|---|---|
| `rag_documents_processed_total` | `rag.documents.processed` | Counter | `status="READY\|FAILED"` | `document-processor` (`DocumentIndexingService`) |
| `rag_indexing_duration_seconds` | `rag.indexing.duration` | Timer | — | `document-processor` (`DocumentIndexingService`) |
| `rag_retrieval_duration_seconds` | `rag.retrieval.duration` | Timer | — | `knowledge-api` (`SearchService`) |
| `rag_llm_request_duration_seconds` | `rag.llm.request.duration` | Timer | `provider`, `status="success\|fallback\|circuit_open"` | `chat-service` (`ResilientAiGateway`) |
| `rag_qa_cache_requests_total` | `rag.qa.cache.requests` | Counter | `result="hit\|miss"` | `chat-service` (`ChatService`) |

### 3.2. Các công cụ local (`docker-compose.yml`)

| Công cụ | Đường dẫn | File cấu hình |
|---|---|---|
| Prometheus | `http://localhost:9090` | `deploy/observability/prometheus.yml` |
| Grafana | `http://localhost:3000` (`admin`/`admin`) | `deploy/observability/grafana/provisioning/` & `dashboards/memora-rag-overview.json` |
| Zipkin | `http://localhost:9411` | `ZIPKIN_ENDPOINT` (`http://localhost:9411/api/v2/spans`) |

---

## 4. Ví dụ truy vấn PromQL (Đã nạp sẵn trên Grafana)

```promql
# Tỷ lệ Q&A Cache Hit (%)
100 * sum(rag_qa_cache_requests_total{result="hit"})
  / clamp_min(sum(rag_qa_cache_requests_total), 1)

# Độ trễ trung bình gọi LLM theo Provider & Trạng thái
sum by (provider, status) (rate(rag_llm_request_duration_seconds_sum[1m]))
  / clamp_min(sum by (provider, status) (rate(rag_llm_request_duration_seconds_count[1m])), 1)
```

---

## 5. Xử lý lỗi & Các trường hợp biên

| Tình huống | Cách xử lý |
|---|---|
| Container Zipkin bị tắt ở local | OpenTelemetry exporter tự hủy span bất đồng bộ, không bao giờ làm chậm hay sập luồng nghiệp vụ. |
| `document-processor` cần mở `/actuator/prometheus` nhưng không nhận traffic user | Bật `spring-boot-starter-webmvc` ở cổng `8083` nhưng không có bất kỳ `@RestController` nghiệp vụ nào — chỉ phục vụ Actuator (`/actuator/health`, `/actuator/prometheus`). |
| Giảm tải tracing khi lên production | Giảm `TRACING_SAMPLING_PROBABILITY` từ `1.0` (dev) xuống `0.1` (10%) qua biến môi trường / K8s ConfigMap. |

---

## 6. Quy ước & Lưu ý nâng cấp
- **Test Metrics trong Unit Test:** Inject `SimpleMeterRegistry` để kiểm chứng chính xác tên metric và giá trị tag mà không cần bật Prometheus.
- **Chuyển lên Kubernetes (Chặng 4.3):** Đổi target trong Prometheus từ `host.docker.internal:<port>` sang Kubernetes Service DNS (`api-gateway:8080`, `knowledge-api:8081`, `chat-service:8082`, `document-processor:8083`).
