> **Language:** [English](../en/kubernetes.md) | [Tiếng Việt](../vi/kubernetes.md)

# Triển khai Kubernetes & Load Test (`deploy/k8s/`, `deploy/loadtest/`)

> **Tóm tắt:** Bộ Kubernetes manifests hoàn chỉnh (Kustomize) để triển khai toàn bộ hệ thống `memora` lên cụm `kind`/`k3d` local với `StatefulSet + PVC`, `Deployment`, Probes, NGINX Ingress, `HPA` auto-scale và kịch bản test tải `k6`.  
> **Phạm vi:** `deploy/k8s/*`, `deploy/loadtest/k6-rag-loadtest.js` · **Phase:** `Phase 4`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Cô lập bằng Namespace:** Toàn bộ tài nguyên nằm trong namespace `memora` (`00-namespace.yaml`).
- **Tách biệt ConfigMap & Secret:** Cấu hình không nhạy cảm đặt trong `ConfigMap/memora-config` (`01-configmap.yaml`), còn mật khẩu DB, MinIO và `GEMINI_API_KEY` đặt trong `Secret/memora-secrets` (file mẫu `02-secret.example.yaml`).
- **Tách Stateful và Stateless:**
  - `StatefulSet + PVC` (`10-stateful-infra.yaml`): `postgres-knowledge` (`pgvector`), `postgres-chat`, `minio`, `redis`, `kafka` giữ nguyên dữ liệu khi Pod restart.
  - `Deployment` (`20-microservices.yaml`): `api-gateway` (`2`), `knowledge-api` (`2`), `chat-service` (`2`), và `document-processor` (`1..4` theo HPA) có đầy đủ `livenessProbe`, `readinessProbe` và `terminationGracePeriodSeconds: 30`.
- **Một cổng biên duy nhất:** `Ingress/memora-ingress` (`40-ingress.yaml`) chỉ mở đường `/api/v1` qua `api-gateway:8080`, giữ `/internal/**` hoàn toàn kín bên trong cluster.

---

## 2. Bản đồ file Manifests (`deploy/k8s/`)

| File | Resource K8s | Vai trò |
|---|---|---|
| `00-namespace.yaml` | `Namespace` | Tạo namespace `memora`. |
| `01-configmap.yaml` | `ConfigMap` | Tên miền Service nội bộ K8s, cấu hình AI provider, rate-limit và tracing. |
| `02-secret.example.yaml` | `Secret` | File mẫu secret cho cụm local (thay `GEMINI_API_KEY` trước khi apply). |
| `10-stateful-infra.yaml` | `StatefulSet`, `Service` | Dữ liệu bền vững cho `postgres-knowledge`, `postgres-chat`, `minio`, `redis`, `kafka`. |
| `20-microservices.yaml` | `Deployment`, `Service` | 4 microservice Spring Boot kèm probes, `requests`/`limits` CPU & RAM, graceful shutdown. |
| `30-hpa.yaml` | `HorizontalPodAutoscaler` | Tự động scale `document-processor` từ `1` → `4` Pod khi CPU > `70%`. |
| `40-ingress.yaml` | `Ingress` | NGINX Ingress định tuyến `memora.local/api/v1` → `api-gateway:8080`. |
| `kustomization.yaml` | `Kustomization` | Gom toàn bộ manifest để triển khai bằng 1 lệnh `kubectl apply -k deploy/k8s/`. |

---

## 3. Các bước triển khai lên cụm `kind` local

```bash
# 1. Build 4 Docker image từ thư mục gốc repo
docker build -f services/api-gateway/Dockerfile -t memora/api-gateway:local .
docker build -f services/knowledge-api/Dockerfile -t memora/knowledge-api:local .
docker build -f services/chat-service/Dockerfile -t memora/chat-service:local .
docker build -f services/document-processor/Dockerfile -t memora/document-processor:local .

# 2. Nạp image vào cụm kind
kind load docker-image memora/api-gateway:local memora/knowledge-api:local memora/chat-service:local memora/document-processor:local

# 3. Triển khai toàn bộ hệ thống
kubectl apply -k deploy/k8s/

# 4. Theo dõi Pod & HPA
kubectl get pods,hpa -n memora -w
```

---

## 4. Kịch bản kiểm chứng tải & chịu lỗi (`k6`)

```bash
# Mở port-forward tới api-gateway và chạy k6
kubectl port-forward -n memora svc/api-gateway 8080:8080
k6 run deploy/loadtest/k6-rag-loadtest.js
```

1. **Kiểm chứng HPA Auto-Scale:** Theo dõi `kubectl get hpa -n memora -w` khi upload đồng loạt nhiều PDF để thấy `document-processor` tự scale `1` → `4` Pod *(cần cài `metrics-server`)*.
2. **Kiểm chứng Kafka Rebalance:** Xóa nóng 1 Pod bằng `kubectl delete pod -n memora -l app=document-processor` giữa lúc xử lý; Kafka tự chuyển partition sang Pod còn lại không mất file.
3. **Kiểm chứng Zero-Downtime Rolling Update:** Chạy `kubectl rollout restart deployment/chat-service -n memora` trong khi `k6` đang bắn request; nhờ `readinessProbe` + `25s` graceful shutdown, không rớt request nào!
