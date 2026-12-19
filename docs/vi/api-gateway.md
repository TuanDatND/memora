> **Language:** [English](../en/api-gateway.md) | [Tiếng Việt](../vi/api-gateway.md)

# API Gateway (`services/api-gateway`)

> **Tóm tắt:** Cổng vào duy nhất ở tầng biên cho mọi request từ client, đảm nhiệm xác thực JWT OIDC (Keycloak), giới hạn tốc độ theo user bằng Redis Lua script nguyên tử, chặn endpoint nội bộ và định tuyến reverse-proxy tới `knowledge-api` và `chat-service`.  
> **Phạm vi:** `services/api-gateway` (`com.tuandatswe.memora.gateway`, cổng `8080`) · **Phase:** `Phase 3`

---

## 1. Tổng quan & Nguyên tắc thiết kế
- **Bài toán giải quyết:** Tập trung toàn bộ bảo mật biên, rate limiting và routing tại một service stateless duy nhất để các microservice bên trong (`knowledge-api`, `chat-service`) chỉ tập trung vào nghiệp vụ và không bao giờ lộ API nội bộ ra Internet.
- **Ranh giới sở hữu dữ liệu:**
  - **Sử dụng:** Redis (`6379`) chỉ cho bộ đếm rate-limit cố định theo phút (`gw:rl:{userId}:{epochMinute}`).
  - **Không sở hữu:** Bất kỳ database PostgreSQL, bucket MinIO hay topic Kafka nào.
- **Quy tắc kiến trúc bắt buộc:**
  - **Không tin header danh tính từ client:** Luôn ghi đè mọi header `X-Owner-Id` do client gửi lên bằng `userId` đã được xác thực từ claim `sub` trong JWT (`PrincipalResolver`).
  - **Chặn tuyệt đối `/internal/**`:** Từ chối bằng `403 Forbidden` ngay ở cả `SecurityConfig` và `RouteResolver`.
  - **Rate Limit nguyên tử:** Thực thi `INCR` + `EXPIRE` trong cùng 1 Redis Lua script để chống race condition khi nhiều request đến đồng thời, và tự fail-open nếu Redis tạm gián đoạn.
  - **Virtual Threads:** Bật `spring.threads.virtual.enabled: true` trên Java 25 giúp xử lý lượng lớn kết nối proxy đồng thời nhẹ nhàng.

---

## 2. Kiến trúc & Luồng hoạt động

```mermaid
flowchart LR
    Client["Web / CLI / Postman"] -->|"HTTPS /api/v1/**\nBearer JWT"| GW["api-gateway (:8080)"]
    GW -.->|"Xác thực JWKS"| Auth["Keycloak (OIDC)"]
    GW -.->|"Lua nguyên tử INCR+EXPIRE\ngw:rl:{userId}:{min}"| Redis[("Redis (:6379)")]
    GW -->|"/api/v1/workspaces/**\n+ X-Owner-Id đã xác thực"| KAPI["knowledge-api (:8081)"]
    GW -->|"/api/v1/conversations/**\n/api/v1/workspaces/*/conversations/**\n+ X-Owner-Id đã xác thực"| Chat["chat-service (:8082)"]
```

---

## 3. Thành phần chính & Hợp đồng

### 3.1. Quy tắc định tuyến (`RouteResolver`)

| Đường dẫn đầu vào | Service đích | Ghi chú |
|---|---|---|
| `/api/v1/workspaces/{wsId}/conversations/**` | `chat-service` (`:8082`) | So khớp trước rule tổng quát `/api/v1/workspaces/**`. |
| `/api/v1/conversations/**` | `chat-service` (`:8082`) | Các API gửi câu hỏi RAG và lấy lịch sử hội thoại. |
| `/api/v1/workspaces/**` | `knowledge-api` (`:8081`) | Các API quản lý workspace và upload/confirm/delete tài liệu. |
| `/internal/**` | **Bị chặn (`403`)** | Chỉ dành cho giao tiếp nội bộ giữa các service. |
| `/actuator/health/**`, `/actuator/prometheus` | Actuator nội bộ | Cho phép gọi không cần JWT để phục vụ K8s probes và Prometheus. |

### 3.2. Khóa Redis & Header trả về

| Thành phần | Định dạng / Giá trị | Mô tả |
|---|---|---|
| Khóa Redis | `gw:rl:{userId}:{epochMinute}` | Bộ đếm theo từng user có TTL `60s` được gắn nguyên tử bằng Lua script. |
| `X-RateLimit-Limit` | vd `60` | Số request tối đa mỗi phút (`memora.gateway.rate-limit.requests-per-minute`). |
| `X-RateLimit-Remaining` | `0..limit` | Số lượt còn lại trong cửa sổ phút hiện tại. |
| `Retry-After` | `1..60` (giây) | Trả kèm khi vượt hạn mức (`429 Too Many Requests`). |

### 3.3. Cấu trúc Package & Class (`com.tuandatswe.memora.gateway`)

| Package | Class chính | Trách nhiệm |
|---|---|---|
| `config` | `GatewayConfig`, `GatewayProperties` | `@ConfigurationProperties(prefix = "memora.gateway")` và bean `proxyRestClient` (connect 3s / read 35s). |
| `security` | `SecurityConfig`, `PrincipalResolver` | Spring Security stateless, OAuth2 JWT Resource Server (bật/tắt qua `GATEWAY_AUTH_ENABLED`), chặn `/internal/**`, và trích xuất claim `sub`. |
| `ratelimit` | `RedisRateLimiterService`, `RateLimitFilter`, `RateLimitDecision` | Bộ giới hạn tốc độ dùng Redis Lua script chạy ngay sau bước xác thực JWT, trả RFC 7807 `ProblemDetail` (`429`) khi quá ngưỡng. |
| `routing` | `RouteResolver`, `GatewayProxyController` | Phân giải service đích, chỉ chuyển tiếp header an toàn (`Content-Type`, `Accept`, `X-Idempotency-Key`), ghi đè `X-Owner-Id` tin cậy và chuyển tiếp nguyên vẹn status/body. |

### 3.4. Kiểm thử tự động
- `RouteResolverTest`: Unit test kiểm tra định tuyến workspace/document sang `knowledge-api`, conversation sang `chat-service`, và từ chối `/internal/**`.
- `RedisRateLimiterServiceTest`: Unit test kiểm tra mẫu khóa `gw:rl:{userId}:{epochMinute}`, tính quota còn lại, `Retry-After` khi vượt giới hạn `429`, và cơ chế fail-open khi Redis sập.

---

## 4. Ví dụ sử dụng & Cấu trúc dữ liệu

### Phản hồi khi vượt giới hạn tốc độ (`429 Too Many Requests`)
```json
{
  "title": "Too Many Requests",
  "status": 429,
  "detail": "Rate limit exceeded (60 requests/minute). Retry after 45s."
}
```

---

## 5. Xử lý lỗi & Các trường hợp biên

| Tình huống | Cách xử lý |
|---|---|
| Client cố tình giả mạo header `X-Owner-Id` | Bị ghi đè hoàn toàn trong `GatewayProxyController.copySafeHeaders()` bằng `PrincipalResolver.resolveTrustedUserId()`. |
| Client gọi `/internal/v1/workspaces/{id}/search` | Bị chặn `403 Forbidden` ở `SecurityConfig` và từ chối ở `RouteResolver`. |
| User gọi quá hạn mức mỗi phút | `RateLimitFilter` ngắt sớm với HTTP `429` (`application/problem+json`) + header `Retry-After` trước khi chạm tới service đích. |
| Redis tạm thời mất kết nối | `RedisRateLimiterService` ghi log cảnh báo và tự fail-open để không làm tê liệt toàn bộ Gateway. |
| Service phía sau (`knowledge-api` / `chat-service`) sập | `GatewayProxyController` trả về HTTP `502 Bad Gateway` (`ProblemDetail`). |

---

## 6. Quy ước & Lưu ý nâng cấp
- **Cấu hình môi trường:** `application.yaml` tự nạp file `.env` ở root. Xem các biến mẫu trong `.env.example`: `KNOWLEDGE_API_BASE_URL`, `CHAT_SERVICE_BASE_URL`, `REDIS_HOST`, `REDIS_PORT`, `GATEWAY_AUTH_ENABLED`, `GATEWAY_RATE_LIMIT_RPM`, `KEYCLOAK_JWK_SET_URI`.
- **Kế hoạch nâng cấp Phase 4:**
  - Đóng gói bằng `Dockerfile` multi-stage nhẹ và triển khai sau NGINX Ingress trên Kubernetes (`replicas: 2` kèm readiness/liveness probes).
  - Truyền header OpenTelemetry `traceparent` để nối liền 1 `traceId` xuyên qua `api-gateway → chat-service → knowledge-api`.
