> **Language:** [English](../en/api-gateway.md) | [Tiếng Việt](../vi/api-gateway.md)

# API Gateway (`services/api-gateway`)

> **Summary:** Single edge entry point for all external client traffic, handling JWT OIDC verification (Keycloak), atomic Redis Lua per-user rate limiting, internal endpoint blocking, and reverse-proxy routing to `knowledge-api` and `chat-service`.  
> **Scope:** `services/api-gateway` (`com.tuandatswe.memora.gateway`, port `8080`) · **Phase:** `Phase 3`

---

## 1. Overview & Design Principles
- **Problem Solved:** Centralizes edge security, rate limiting, and routing in one stateless service so downstream microservices (`knowledge-api`, `chat-service`) stay focused on business logic and never expose internal endpoints to public traffic.
- **Data Ownership & Boundaries:**
  - **Uses:** Redis (`6379`) exclusively for fixed-window per-user rate-limit counters (`gw:rl:{userId}:{epochMinute}`).
  - **Does NOT own:** Any PostgreSQL database, MinIO bucket, or Kafka topic.
- **Architectural Rules:**
  - **Zero Trust on Client Identity Headers:** Strips/overwrites any client-supplied `X-Owner-Id` and injects the trusted `userId` extracted from the verified JWT `sub` claim (`PrincipalResolver`).
  - **Strict Internal Isolation:** Blocks `/internal/**` (`403 Forbidden`) at both Spring Security and `RouteResolver` layers.
  - **Atomic Rate Limiting:** Uses a single Redis Lua script (`INCR` + `EXPIRE` on first hit) to prevent race conditions under concurrent traffic, and fails open if Redis is temporarily unavailable.
  - **Virtual Threads:** Runs on Java 25 Virtual Threads (`spring.threads.virtual.enabled: true`) for high-concurrency proxy I/O.

---

## 2. Architecture & Flow

```mermaid
flowchart LR
    Client["Web / CLI / Postman"] -->|"HTTPS /api/v1/**\nBearer JWT"| GW["api-gateway (:8080)"]
    GW -.->|"Verify JWKS"| Auth["Keycloak (OIDC)"]
    GW -.->|"Atomic Lua INCR+EXPIRE\ngw:rl:{userId}:{min}"| Redis[("Redis (:6379)")]
    GW -->|"/api/v1/workspaces/**\n+ verified X-Owner-Id"| KAPI["knowledge-api (:8081)"]
    GW -->|"/api/v1/conversations/**\n/api/v1/workspaces/*/conversations/**\n+ verified X-Owner-Id"| Chat["chat-service (:8082)"]
```

---

## 3. Core Components & Contracts

### 3.1. Routing Rules (`RouteResolver`)

| Incoming Path | Target Service | Notes |
|---|---|---|
| `/api/v1/workspaces/{wsId}/conversations/**` | `chat-service` (`:8082`) | Matched before generic `/api/v1/workspaces/**`. |
| `/api/v1/conversations/**` | `chat-service` (`:8082`) | Message Q&A and history endpoints. |
| `/api/v1/workspaces/**` | `knowledge-api` (`:8081`) | Workspaces and document upload/confirm/delete endpoints. |
| `/internal/**` | **Blocked (`403`)** | Strictly internal service-to-service traffic only. |
| `/actuator/health/**`, `/actuator/prometheus` | Local Actuator | Permitted without JWT for Kubernetes probes and Prometheus scraping. |

### 3.2. Redis Keys & Response Headers

| Item | Format / Value | Description |
|---|---|---|
| Redis key | `gw:rl:{userId}:{epochMinute}` | Per-user counter with atomic `60s` TTL set via Lua script. |
| `X-RateLimit-Limit` | e.g. `60` | Configured maximum requests per minute (`memora.gateway.rate-limit.requests-per-minute`). |
| `X-RateLimit-Remaining` | `0..limit` | Remaining quota in the current minute window. |
| `Retry-After` | `1..60` (seconds) | Included on HTTP `429 Too Many Requests` responses. |

### 3.3. Package & Class Structure (`com.tuandatswe.memora.gateway`)

| Package | Key Classes | Responsibility |
|---|---|---|
| `config` | `GatewayConfig`, `GatewayProperties` | `@ConfigurationProperties(prefix = "memora.gateway")` and `proxyRestClient` bean (3s connect / 35s read timeout). |
| `security` | `SecurityConfig`, `PrincipalResolver` | Stateless Spring Security filter chain, OAuth2 JWT Resource Server (toggleable via `GATEWAY_AUTH_ENABLED`), `/internal/**` denial, and `sub` claim extraction. |
| `ratelimit` | `RedisRateLimiterService`, `RateLimitFilter`, `RateLimitDecision` | Atomic Redis Lua script rate limiter running after JWT authentication, returning RFC 7807 `ProblemDetail` (`429`) when exceeded. |
| `routing` | `RouteResolver`, `GatewayProxyController` | Path matching, safe header forwarding (`Content-Type`, `Accept`, `X-Idempotency-Key`), trusted `X-Owner-Id` injection, and transparent status/body proxying. |

### 3.4. Automated Tests
- `RouteResolverTest`: Unit tests verifying workspace/document vs conversation routing and rejection of `/internal/**` and unknown paths.
- `RedisRateLimiterServiceTest`: Unit tests verifying atomic Lua script key format (`gw:rl:{userId}:{epochMinute}`), remaining quota calculation, `429` `Retry-After` seconds, and fail-open behavior when Redis is down.

---

## 4. Examples & Payloads

### Rate Limit Exceeded (`429 Too Many Requests`)
```json
{
  "title": "Too Many Requests",
  "status": 429,
  "detail": "Rate limit exceeded (60 requests/minute). Retry after 45s."
}
```

---

## 5. Error Handling & Edge Cases

| Scenario | Handling |
|---|---|
| Client spoofs `X-Owner-Id` header | Overwritten unconditionally by `GatewayProxyController.copySafeHeaders()` with `PrincipalResolver.resolveTrustedUserId()`. |
| Client calls `/internal/v1/workspaces/{id}/search` | Denied with `403 Forbidden` by `SecurityConfig` and rejected by `RouteResolver`. |
| User exceeds per-minute quota | `RateLimitFilter` short-circuits with HTTP `429` (`application/problem+json`) + `Retry-After` header before proxying downstream. |
| Redis temporarily unavailable | `RedisRateLimiterService` logs a warning and fails open so gateway traffic continues uninterrupted. |
| Downstream service (`knowledge-api` / `chat-service`) unreachable | `GatewayProxyController` returns HTTP `502 Bad Gateway` (`ProblemDetail`). |

---

## 6. Conventions & Evolution Notes
- **Environment Configuration:** `application.yaml` imports root `.env`. Key variables (see `.env.example`): `KNOWLEDGE_API_BASE_URL`, `CHAT_SERVICE_BASE_URL`, `REDIS_HOST`, `REDIS_PORT`, `GATEWAY_AUTH_ENABLED`, `GATEWAY_RATE_LIMIT_RPM`, `KEYCLOAK_JWK_SET_URI`.
- **Phase 4 Planned Upgrades:**
  - Package with a lightweight multi-stage `Dockerfile` and deploy behind Kubernetes NGINX Ingress (`replicas: 2` with readiness/liveness probes).
  - Propagate OpenTelemetry `traceparent` headers to correlate traces across `api-gateway → chat-service → knowledge-api`.
