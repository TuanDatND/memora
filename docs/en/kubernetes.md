> **Language:** [English](../en/kubernetes.md) | [Tiếng Việt](../vi/kubernetes.md)

# Kubernetes Deployment & Load Testing (`deploy/k8s/`, `deploy/loadtest/`)

> **Summary:** Complete Kubernetes manifest suite (Kustomize) for deploying `memora` on local `kind`/`k3d` clusters with StatefulSets + PVCs, stateless Deployments, Probes, NGINX Ingress, HPA auto-scaling, and `k6` load testing.  
> **Scope:** `deploy/k8s/*`, `deploy/loadtest/k6-rag-loadtest.js` · **Phase:** `Phase 4`

---

## 1. Overview & Design Principles
- **Namespace Isolation:** All resources live inside the `memora` namespace (`00-namespace.yaml`).
- **Config vs Secrets Separation:** Non-sensitive service URLs and tuning parameters live in `ConfigMap/memora-config` (`01-configmap.yaml`), while DB passwords, MinIO credentials, and `GEMINI_API_KEY` live in `Secret/memora-secrets` (`02-secret.example.yaml` template).
- **Stateful vs Stateless Separation:**
  - `StatefulSet + PVC` (`10-stateful-infra.yaml`): `postgres-knowledge` (`pgvector`), `postgres-chat`, `minio`, `redis`, `kafka` preserve data across Pod restarts.
  - `Deployment` (`20-microservices.yaml`): `api-gateway` (`2`), `knowledge-api` (`2`), `chat-service` (`2`), and `document-processor` (`1..4` via HPA) with `livenessProbe`, `readinessProbe`, and `terminationGracePeriodSeconds: 30`.
- **Single Edge Exposure:** `Ingress/memora-ingress` (`40-ingress.yaml`) exposes only `/api/v1` via `api-gateway:8080`, keeping `/internal/**` unreachable from outside the cluster.

---

## 2. Manifest Map (`deploy/k8s/`)

| File | Kind(s) | Purpose |
|---|---|---|
| `00-namespace.yaml` | `Namespace` | Creates `memora` namespace. |
| `01-configmap.yaml` | `ConfigMap` | Internal K8s DNS URLs, AI provider settings, rate-limit & tracing config. |
| `02-secret.example.yaml` | `Secret` | Local dev credentials template (replace `GEMINI_API_KEY` before applying). |
| `10-stateful-infra.yaml` | `StatefulSet`, `Service` | Persistent `postgres-knowledge`, `postgres-chat`, `minio`, `redis`, `kafka`. |
| `20-microservices.yaml` | `Deployment`, `Service` | All 4 Spring Boot microservices with probes, resource requests/limits, graceful shutdown. |
| `30-hpa.yaml` | `HorizontalPodAutoscaler` | Auto-scales `document-processor` from `1` to `4` Pods when CPU > `70%`. |
| `40-ingress.yaml` | `Ingress` | NGINX Ingress routing `memora.local/api/v1` → `api-gateway:8080`. |
| `kustomization.yaml` | `Kustomization` | Enables single-command deploy via `kubectl apply -k deploy/k8s/`. |

---

## 3. Deploying on Local `kind` Cluster

```bash
# 1. Build all 4 local Docker images from monorepo root
docker build -f services/api-gateway/Dockerfile -t memora/api-gateway:local .
docker build -f services/knowledge-api/Dockerfile -t memora/knowledge-api:local .
docker build -f services/chat-service/Dockerfile -t memora/chat-service:local .
docker build -f services/document-processor/Dockerfile -t memora/document-processor:local .

# 2. Load images into kind cluster
kind load docker-image memora/api-gateway:local memora/knowledge-api:local memora/chat-service:local memora/document-processor:local

# 3. Apply all manifests
kubectl apply -k deploy/k8s/

# 4. Watch pods & HPA
kubectl get pods,hpa -n memora -w
```

---

## 4. Verification & Chaos Testing Playbook (`k6`)

```bash
# Forward api-gateway locally and run k6 load test
kubectl port-forward -n memora svc/api-gateway 8080:8080
k6 run deploy/loadtest/k6-rag-loadtest.js
```

1. **HPA Auto-Scale Verification:** Watch `kubectl get hpa -n memora -w` during bulk PDF uploads to observe `document-processor` scaling from `1` → `4` Pods (requires `metrics-server`).
2. **Kafka Partition Rebalance:** Run `kubectl delete pod -n memora -l app=document-processor` mid-upload; Kafka rebalances partitions to surviving Pods without losing documents.
3. **Zero-Downtime Rolling Update:** Run `kubectl rollout restart deployment/chat-service -n memora` while `k6` is running; `readinessProbe` + `25s` graceful shutdown prevents dropped requests.
