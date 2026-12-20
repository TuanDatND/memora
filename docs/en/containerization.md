> **Language:** [English](../en/containerization.md) | [Tiếng Việt](../vi/containerization.md)

# Containerization, Health Probes & Graceful Shutdown

> **Summary:** Multi-stage Dockerfiles, `.dockerignore` hygiene, Kubernetes liveness/readiness probes, and graceful shutdown configuration across all four `memora` microservices.  
> **Scope:** `.dockerignore`, `services/*/Dockerfile`, `services/*/src/main/resources/application.yaml` · **Phase:** `Phase 4`

---

## 1. Overview & Design Principles
- **Multi-Stage Minimal Images:** Every service compiles its fat JAR in `eclipse-temurin:25-jdk-alpine` (Stage 1) and runs on `eclipse-temurin:25-jre-alpine` (Stage 2)—shipping zero JDK compilers, Gradle caches, or source files in the final image.
- **Container Security & Memory Safety:**
  - Runs as a dedicated **non-root user** (`appuser:appgroup`) to limit blast radius in Kubernetes.
  - Passes `-XX:MaxRAMPercentage=75.0` so the JVM sizes its heap relative to Kubernetes cgroup memory limits rather than host RAM.
  - `.dockerignore` excludes `.env`, `.git`, `private/`, and `build/` so secrets are never baked into Docker layers.
- **Zero-Downtime Rolling Updates:**
  - `server.shutdown: graceful` + `spring.lifecycle.timeout-per-shutdown-phase: 25s` pairs with Kubernetes `terminationGracePeriodSeconds: 30` so in-flight HTTP requests and Kafka batches finish cleanly before `SIGKILL`.
  - Dedicated `/actuator/health/liveness` and `/actuator/health/readiness` probes separate "restart stuck process" from "stop routing new traffic while warming up or shutting down".

---

## 2. Core Artifacts & Build Commands

| Service | Dockerfile | Port | Build Command (from repo root) |
|---|---|---|---|
| `api-gateway` | `services/api-gateway/Dockerfile` | `8080` | `docker build -f services/api-gateway/Dockerfile -t memora/api-gateway:local .` |
| `knowledge-api` | `services/knowledge-api/Dockerfile` | `8081` | `docker build -f services/knowledge-api/Dockerfile -t memora/knowledge-api:local .` |
| `chat-service` | `services/chat-service/Dockerfile` | `8082` | `docker build -f services/chat-service/Dockerfile -t memora/chat-service:local .` |
| `document-processor` | `services/document-processor/Dockerfile` | `8083` | `docker build -f services/document-processor/Dockerfile -t memora/document-processor:local .` |

---

## 3. Probe & Shutdown Endpoints

| Endpoint | Probe Type | Behavior |
|---|---|---|
| `GET /actuator/health/liveness` | K8s `livenessProbe` | Verifies JVM internal `LivenessState` (`CORRECT`); K8s restarts the Pod only if broken. |
| `GET /actuator/health/readiness` | K8s `readinessProbe` | Verifies `ReadinessState` (`ACCEPTING_TRAFFIC`); immediately flips to `REFUSING_TRAFFIC` on `SIGTERM` so K8s removes the Pod from Service endpoints while in-flight requests drain for up to `25s`. |
