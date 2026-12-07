<!-- Language Switcher (update relative path to match this file) -->
> **Language:** [English](../en/<path-to-doc>.md) | [Tiếng Việt](../vi/<path-to-doc>.md)

# <Tên Module / Tính năng> (`<module-or-feature-name>`)

> **Tóm tắt / Summary:** Mô tả ngắn 1–2 câu về mục đích và vai trò của module/tính năng này trong hệ thống `memora`.  
> **Phạm vi / Scope:** `<services/... | libs/...>` · **Phase:** `<Phase X>`

---

## 1. Tổng quan & Nguyên tắc thiết kế (Overview & Design Principles)
- Bài toán giải quyết là gì?
- Ranh giới sở hữu dữ liệu / trách nhiệm (những gì thuộc phạm vi này và những gì **không** thuộc phạm vi này).
- Các quy tắc kiến trúc bắt buộc phải giữ vững.

---

## 2. Kiến trúc & Luồng hoạt động (Architecture & Flow)
*(Tùy chọn: thêm sơ đồ Mermaid `flowchart` hoặc `sequenceDiagram` nếu có luồng tương tác giữa nhiều thành phần).*

```mermaid
flowchart LR
    A["Component A"] --> B["Component B"]
```

---

## 3. Thành phần chính & Hợp đồng (Core Components & Contracts)
Liệt kê bảng các class, API endpoint, Kafka topic/event, bảng DB, hoặc khóa Redis quan trọng:

| Thành phần / Đường dẫn | Kiểu / Vai trò | Mô tả |
|---|---|---|
| `<Name>` | `<API / Event / Entity / Config>` | `<Mô tả ngắn>` |

---

## 4. Ví dụ sử dụng / Cấu trúc dữ liệu (Examples & Payloads)
*(Ví dụ Request/Response JSON, Kafka Event JSON, hoặc đoạn code khởi tạo chuẩn).*

```json
{
  "example": "value"
}
```

---

## 5. Xử lý lỗi & Các trường hợp biên (Error Handling & Edge Cases)
| Tình huống | Cách xử lý |
|---|---|
| `<Lỗi / Edge case>` | `<Retry / DLQ / Idempotency / HTTP status...>` |

---

## 6. Quy ước & Lưu ý nâng cấp (Conventions & Evolution Notes)
- Cách các module/service khác tích hợp hoặc khai báo dependency.
- Lưu ý về tương thích ngược (backward compatibility), cấu hình môi trường (`.env`), hoặc migration khi thay đổi sau này.
