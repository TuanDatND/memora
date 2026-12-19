> **Language:** [English](../en/containerization.md) | [Tiếng Việt](../vi/containerization.md)

# Đóng gói Docker, Health Probes & Graceful Shutdown

> **Tóm tắt:** Cấu hình `Dockerfile` multi-stage, `.dockerignore`, Kubernetes liveness/readiness probes và graceful shutdown cho cả 4 microservice của `memora`.  
> **Phạm vi:** `.dockerignore`, `services/*/Dockerfile`, `services/*/src/main/resources/application.yaml` · **Phase:** `Phase 4`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Image Multi-Stage siêu gọn:** Mỗi service biên dịch `bootJar` trên `eclipse-temurin:25-jdk-alpine` (Stage 1) rồi chỉ copy duy nhất file `/app/app.jar` sang `eclipse-temurin:25-jre-alpine` (Stage 2) — không mang theo JDK, Gradle cache hay mã nguồn vào image chạy thật.
- **Bảo mật & An toàn RAM trong Container:**
  - Chạy bằng **non-root user** (`appuser:appgroup`) chuẩn bảo mật Kubernetes.
  - Truyền `-XX:MaxRAMPercentage=75.0` để JVM tính kích thước Heap theo `limits.memory` của Pod K8s (tránh OOMKill khi parse PDF).
  - `.dockerignore` loại bỏ `.env`, `.git`, `private/` và `build/` để secret không bao giờ bị đóng gói nhầm vào Docker image.
- **Rolling Update không rớt request:**
  - `server.shutdown: graceful` + `spring.lifecycle.timeout-per-shutdown-phase: 25s` khớp với `terminationGracePeriodSeconds: 30` của K8s — request đang chạy dở hoặc batch Kafka đang xử lý có tối đa 25s để hoàn tất trước khi Pod tắt hẳn.
  - Tách riêng `/actuator/health/liveness` (kiểm tra process còn sống) và `/actuator/health/readiness` (kiểm tra sẵn sàng nhận traffic mới).

---

## 2. Danh sách Dockerfile & Lệnh build

| Service | Dockerfile | Cổng | Lệnh build (chạy tại thư mục gốc repo) |
|---|---|---|---|
| `api-gateway` | `services/api-gateway/Dockerfile` | `8080` | `docker build -f services/api-gateway/Dockerfile -t memora/api-gateway:local .` |
| `knowledge-api` | `services/knowledge-api/Dockerfile` | `8081` | `docker build -f services/knowledge-api/Dockerfile -t memora/knowledge-api:local .` |
| `chat-service` | `services/chat-service/Dockerfile` | `8082` | `docker build -f services/chat-service/Dockerfile -t memora/chat-service:local .` |
| `document-processor` | `services/document-processor/Dockerfile` | `8083` | `docker build -f services/document-processor/Dockerfile -t memora/document-processor:local .` |

---

## 3. Cơ chế Health Probes & Graceful Shutdown

| Endpoint | Loại Probe | Hành vi |
|---|---|---|
| `GET /actuator/health/liveness` | K8s `livenessProbe` | Kiểm tra `LivenessState` (`CORRECT`); K8s chỉ restart Pod khi trạng thái này hỏng. |
| `GET /actuator/health/readiness` | K8s `readinessProbe` | Kiểm tra `ReadinessState` (`ACCEPTING_TRAFFIC`); khi nhận `SIGTERM`, Spring lập tức chuyển sang `REFUSING_TRAFFIC` để K8s ngắt traffic mới trong khi Pod hoàn tất các request đang chạy dở (tối đa `25s`). |
