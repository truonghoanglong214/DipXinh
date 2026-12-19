# Design Spec — DipXinh Support Tickets, Storefront Chat & Dedicated Python AI Service

> **Date:** 2026-12-19
> **Status:** Draft — Pending User Approval
> **Architecture Style:** Spring Boot 4 Modular Monolith (`backend/`) + Dedicated Python FastAPI AI Microservice (`ai-service/`) + React 19 SPA (`frontend/`)

---

## 1. Intent & Why

Bổ sung 2 năng lực vận hành và trải nghiệm khách hàng thực chiến cho DịpXinh, đồng thời nâng tầm kiến trúc dự án lên mô hình **Polyglot Multi-Service + Agentic AI** (giàu giá trị cho cả vận hành shop lẫn hồ sơ năng lực kỹ thuật):

1. **Hỗ trợ & Khiếu nại Shop → Platform Admin (Support Tickets + AI Auto-Triage):**
   - Cho phép chủ cửa hàng / quản lý báo lỗi hệ thống, thắc mắc gói SaaS hoặc sự cố đơn hàng kèm ảnh chụp màn hình lên System Admin và theo dõi tiến độ xử lý minh bạch.
   - Tích hợp **AI Auto-Triage bất đồng bộ** đọc mô tả + ảnh chụp lỗi + trạng thái sức khỏe shop (gói SaaS, outbox lỗi, số đơn mở) để tự phân loại mức ưu tiên, tóm tắt nguyên nhân nghi ngờ và soạn nháp phản hồi cho Platform Admin duyệt.
   - Bổ sung **AI Business Insights** trên trang Tài chính chủ shop để tóm tắt cơ hội tăng trưởng và cảnh báo rủi ro cọc/tồn kho từ số liệu thật.
2. **Nhắn tin Storefront ↔ Shop + AI Stylist & Outfit Concierge (Multimodal + Real-time Inventory Grounding):**
   - Cho phép khách vãng lai (Guest) và khách đã đăng nhập nhắn tin trực tiếp với cửa hàng ngay trên Storefront.
   - Nâng cấp vượt xa chatbot FAQ thông thường: khách có thể mô tả dịp/dáng người/ngân sách/ngày thuê **hoặc gửi ảnh phong cách tham khảo** → `ai-service` gọi công cụ tra cứu dữ liệu thật từ Backend (catalog, sweep-line lịch trống theo ngày, tồn bán, lịch thử đồ, tra đơn hàng) và trả về **Rich Product Recommendation Cards** kèm nút 1 chạm *Đặt thuê* / *Hẹn thử đồ*.
   - Đảm bảo **Human Handoff** mượt mà: ngay khi nhân viên shop trả lời hoặc khách yêu cầu gặp người thật, AI tự nhường quyền và xuất bản tóm tắt hội thoại (AI Copilot Summary) + nút gợi ý câu trả lời cho nhân viên.

---

## 2. Approaches Considered

| Approach | Summary | Trade-offs | Decision |
|---|---|---|---|
| **A. Monolith-only + SSE + Cloud LLM** | Gọi Gemini API trực tiếp trong Spring Boot (3 containers) | Deploy tối giản nhất nhưng không có AI service độc lập và khó mở rộng pipeline Python/AI | Rejected by user |
| **B. Polyglot (Spring Boot + Python FastAPI `ai-service`) + SSE/Polling + Gemini API** | Tách `ai-service` (Python FastAPI) làm container thứ 4 trong `compose.prod.yaml`; Spring Boot giữ Auth/RBAC/Multi-tenant/DB và expose Internal Read-Only Tool APIs; Chat dùng REST + SSE (fallback polling) | Thêm 1 container nhẹ (~150MB RAM, zero GPU), giữ triển khai VPS cực gọn (`docker compose up -d --build`), đảm bảo bảo mật Multi-tenant tuyệt đối và kiến trúc đẹp chuẩn thực chiến | **Selected** |
| **C. Polyglot + WebSocket STOMP + Self-host Ollama/pgvector** | Dùng WebSocket STOMP và self-host LLM | Phức tạp Auth/Nginx/reconnect, cần GPU/RAM lớn, khó deploy VPS nhỏ | Rejected |

---

## 3. Goals, Non-Goals & Anti-Goals

### Goals
- Tách sạch **`ai-service/` (Python 3.12 + FastAPI)** có Dockerfile, healthcheck, unit tests (`pytest`), cấu hình provider linh hoạt qua env (mặc định **Gemini API**, hỗ trợ override model/base URL).
- Giữ nguyên nguyên tắc **Spring Boot là Source of Truth duy nhất cho PostgreSQL**: `ai-service` **không kết nối trực tiếp DB**, chỉ gọi Internal Tool API có xác thực `X-Internal-Service-Key` và luôn ép cứng `shopId`.
- Giữ **Graceful Degradation 100%**: khi `AI_SERVICE_ENABLED=false`, thiếu API key, hết quota AI, hoặc `ai-service` lỗi/timeout → Ticket vẫn gửi & xử lý bình thường, Chat Storefront vẫn nhắn 2 chiều bình thường giữa khách và shop.
- Tương thích **Hybrid Guest Checkout**: khách không cần đăng nhập vẫn chat được qua `visitorToken` ký/hash (lưu `localStorage` theo `shopSlug`), tùy chọn để lại Tên + SĐT.
- Cập nhật `infra/docker/compose.prod.yaml`, `.env.prod.example`, `frontend/nginx.conf` (tắt buffering cho SSE) để deploy production bằng 1 lệnh duy nhất.

### Non-Goals
- Không làm Virtual Try-On (ghép ảnh mặt/người mặc đồ — để riêng phase A01 sau).
- Không cho AI tự tạo đơn hàng, tự trừ kho, tự đổi giá hay tự hoàn tiền cọc (AI chỉ **read-only**, mọi hành động chốt đơn do khách bấm card hoặc nhân viên thực hiện).
- Không dùng WebSocket/Redis ở giai đoạn này (chạy single-instance VPS với SSE in-memory broker + fallback polling 4s).
- Không cài thêm thư viện ngoài vào `frontend/package.json` (giữ Zero Extra Dependencies).

### Anti-Goals (Thất bại nghiệp vụ dù chạy kỹ thuật)
- AI gợi ý sản phẩm của shop A cho khách đang xem shop B (rò rỉ multi-tenant).
- AI bịa sản phẩm/giá hoặc gợi ý sản phẩm đã hết lịch vào ngày khách hỏi.
- AI tiết lộ thông tin đơn hàng của người khác khi chưa xác thực đúng `orderCode + phone`.
- AI tiếp tục nhắn chen vào khi nhân viên shop đang trực tiếp chat với khách.

---

## 4. System Architecture & Clean/Hexagonal Module Boundaries

Cả **Backend (Java / Spring Modulith)** và **AI Service (Python / FastAPI)** đều áp dụng đồng nhất **Clean / Hexagonal Architecture (Ports & Adapters)** với **automated architecture guardrail tests** ở cả hai phía (`ArchitectureTest.java` bằng ArchUnit và `test_clean_architecture.py` bằng Python AST):

```
[React 19 SPA / Nginx]  (5-layer FE: app / domains / features / shared)
    │  REST + SSE (/v1/...)
    ▼
[Spring Boot 4 Backend — 11 Spring Modulith modules, Hexagonal per module]
  ├── identity (chứa InternalServiceAuthFilter cùng SecurityConfig — không vi phạm biên giới module)
  ├── catalog / inventory / booking / sales / operations / finance / reporting / notification / shared
  └── support (NEW module — chuẩn Hexagonal 4 tầng)
        ├── internal/domain/                (Pure Java Entities, Value Objects, Business Rules — 0% Spring/JPA)
        ├── internal/application/
        │     ├── port/out/                 (SupportTicketRepository, ChatConversationRepository, AiServicePort, ChatEventStreamPort, SupportMediaStoragePort)
        │     └── service/                  (Use Cases: SupportTicketService, AiTicketTriageWorker, StorefrontChatService, ShopInboxService, InternalAiToolService, ShopAiInsightsService)
        ├── internal/infrastructure/        (Adapters: JPA Entities + Jpa*RepositoryAdapter, RestAiServiceAdapter, InMemoryChatSseBrokerAdapter, LocalSupportMediaStorageAdapter)
        └── internal/web/                   (Controllers + Web DTOs — không import infrastructure)
    │
    │  Internal Docker Network (HTTP + X-Internal-Service-Key)
    ▼
[Python FastAPI `ai-service` (port 8000, internal only — chuẩn Clean/Hexagonal 4 tầng)]
  ├── app/domain/                           (Pure Python dataclasses/Enums/Policies — 0% FastAPI/httpx/Pydantic)
  ├── app/application/
  │     ├── ports/                          (Protocol interfaces: LlmProviderPort, ShopToolsPort)
  │     └── use_cases/                      (StylistReplyUseCase, StylistCopilotUseCase, TriageTicketUseCase, ShopInsightsUseCase)
  ├── app/infrastructure/                   (Adapters: GeminiLlmAdapter, HttpShopToolsAdapter, Settings)
  └── app/presentation/                     (FastAPI Routers, HTTP Pydantic DTOs, Auth Dependency & Composition Root DI)
    │
    ▼
[Google Gemini API (generativelanguage.googleapis.com)]
```

### Global Constraints
- **Backend Clean/Hexagonal & Spring Modulith:** Java 21, Spring Boot 4.1.1, Spring Modulith 2.1.1 (`ArchitectureTest` cập nhật đúng **11 modules**; `..internal.domain..` không import Spring/JPA/web/infra; `..internal.web..` không import `..internal.infrastructure..`; riêng module mới `support` khóa thêm `..support.internal.application..` không import `..support.internal.infrastructure..` hay `..support.internal.web..`). `InternalServiceAuthFilter` đặt trong `identity.internal.security` để không tạo phụ thuộc vòng `identity ↔ support`.
- **Database:** Không sửa migration `V1–V18`; toàn bộ schema mới nằm trong `V19__support_tickets_and_storefront_chat.sql` (`FlywayMigrationTest` cập nhật kiểm tra 19 migrations).
- **Frontend:** React 19 + Tailwind CSS v4 + `lucide-react`, giữ nguyên `frontend/package.json` (Zero Extra Dependencies), đúng 5 tầng (`domains/support` khớp 1–1 module `support` BE), tuân thủ `docs/frontend/DESIGN_SYSTEM.md` (Modern Atelier Precision, `<TenantThemeScope>`, native `<Dialog>`/`<Drawer>`).
- **Python AI Service Clean Architecture:** Python 3.12, FastAPI, Pydantic v2, `httpx`, `pytest` (dependency tối giản, image < 250MB). Tầng `app/domain/` thuần Python (không import `fastapi`/`httpx`/`pydantic`/`infrastructure`/`presentation`), tầng `app/application/` chỉ phụ thuộc `app/domain/` + `ports/` (Protocol), ép buộc tự động bằng `tests/architecture/test_clean_architecture.py` (AST import checker).
- **Security:**
  - Mọi endpoint `/v1/internal/ai/**` từ chối `401` nếu thiếu/sai `X-Internal-Service-Key` (constant-time compare) hoặc nếu secret rỗng.
  - Mọi upload ảnh (ticket attachment & guest chat image) đều đi qua kiểm tra magic-bytes (`PNG/JPEG/WEBP`), giới hạn dung lượng (ticket 5MB, guest chat 3MB) và rate-limit IP.
  - Guest chat token dài 32 bytes random (`SecureRandom`), chỉ lưu SHA-256 hex trong DB.
  - `ai-service` container KHÔNG mở host port trong `compose.prod.yaml`.

---

## 5. Data Model (`V19__support_tickets_and_storefront_chat.sql`)

1. **`support_tickets`:**
   - `id uuid PK`, `ticket_code varchar(32) UNIQUE NOT NULL`, `shop_id uuid NOT NULL REFERENCES shops(id)`, `created_by_user_id uuid NOT NULL REFERENCES app_users(id)`
   - `category varchar(32) NOT NULL CHECK (IN ('BUG_SYSTEM','BILLING_SAAS','ORDER_PAYMENT','ACCOUNT_ACCESS','FEATURE_REQUEST','OTHER'))`
   - `priority varchar(16) NOT NULL DEFAULT 'MEDIUM' CHECK (IN ('LOW','MEDIUM','HIGH','URGENT'))`
   - `status varchar(24) NOT NULL DEFAULT 'OPEN' CHECK (IN ('OPEN','IN_PROGRESS','WAITING_SHOP','RESOLVED','CLOSED'))`
   - `subject varchar(200) NOT NULL`, `description text NOT NULL`, `page_url varchar(500)`, `attachments jsonb NOT NULL DEFAULT '[]'::jsonb`
   - `ai_triage_status varchar(20) NOT NULL DEFAULT 'PENDING' CHECK (IN ('PENDING','PROCESSING','COMPLETED','FAILED','SKIPPED'))`
   - `ai_triage_attempts integer NOT NULL DEFAULT 0`, `ai_triage_next_attempt_at timestamptz NOT NULL DEFAULT now()`, `ai_triage_result jsonb`
   - `assigned_admin_user_id uuid REFERENCES app_users(id)`, `resolved_at timestamptz`, `closed_at timestamptz`, `created_at timestamptz NOT NULL DEFAULT now()`, `updated_at timestamptz NOT NULL DEFAULT now()`
2. **`support_ticket_messages`:**
   - `id uuid PK`, `ticket_id uuid NOT NULL REFERENCES support_tickets(id) ON DELETE CASCADE`, `sender_user_id uuid NOT NULL REFERENCES app_users(id)`
   - `sender_role varchar(24) NOT NULL CHECK (IN ('SHOP_MEMBER','PLATFORM_ADMIN'))`
   - `body text NOT NULL`, `attachments jsonb NOT NULL DEFAULT '[]'::jsonb`, `is_internal_note boolean NOT NULL DEFAULT false`, `created_at timestamptz NOT NULL DEFAULT now()`
3. **`chat_conversations`:**
   - `id uuid PK`, `shop_id uuid NOT NULL REFERENCES shops(id)`, `customer_user_id uuid REFERENCES app_users(id)`, `customer_profile_id uuid REFERENCES customer_profiles(id)`
   - `visitor_token_hash varchar(64)`, `guest_name varchar(120)`, `guest_phone varchar(32)`
   - `status varchar(20) NOT NULL DEFAULT 'OPEN' CHECK (IN ('OPEN','RESOLVED'))`
   - `ai_mode varchar(20) NOT NULL DEFAULT 'AI_ACTIVE' CHECK (IN ('AI_ACTIVE','HUMAN_HANDOFF','AI_DISABLED'))`
   - `ai_summary text`, `ai_turns_used integer NOT NULL DEFAULT 0`
   - `last_message_preview varchar(300)`, `last_message_at timestamptz NOT NULL DEFAULT now()`, `unread_for_shop integer NOT NULL DEFAULT 0`, `unread_for_customer integer NOT NULL DEFAULT 0`
   - `created_at timestamptz NOT NULL DEFAULT now()`, `updated_at timestamptz NOT NULL DEFAULT now()`
4. **`chat_messages`:**
   - `id uuid PK`, `conversation_id uuid NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE`, `shop_id uuid NOT NULL REFERENCES shops(id)`
   - `sender_type varchar(20) NOT NULL CHECK (IN ('CUSTOMER','SHOP_STAFF','AI_STYLIST','SYSTEM'))`, `sender_user_id uuid REFERENCES app_users(id)`
   - `body text NOT NULL`, `attachments jsonb NOT NULL DEFAULT '[]'::jsonb`, `structured_cards jsonb NOT NULL DEFAULT '[]'::jsonb`, `metadata jsonb NOT NULL DEFAULT '{}'::jsonb`
   - `created_at timestamptz NOT NULL DEFAULT now()`
5. **Mở rộng `shop_settings`:**
   - `ai_stylist_enabled boolean NOT NULL DEFAULT true`
   - `ai_stylist_persona text`
   - `ai_monthly_turn_limit integer NOT NULL DEFAULT 500`

---

## 6. Key Flows & Business Rules

### Flow 1: Shop Support Ticket + Async AI Triage
- Quyền tạo/xem/trả lời ở Shop: `OWNER` và `MANAGER` (STAFF không gửi khiếu nại hệ thống). Shop `SUSPENDED`/`RESTRICTED` **vẫn được tạo và theo dõi ticket** để liên hệ Platform Admin mở khóa/gia hạn!
- Khi Shop tạo ticket:
  1. Lưu `support_tickets` (`status=OPEN`, `ai_triage_status = aiEnabled ? PENDING : SKIPPED`).
  2. Gửi Email thông báo tới Platform Admin qua `EmailOutboxApi` (chống spam tối đa 10 ticket/shop/ngày).
  3. `AiTicketTriageWorker` (`@Scheduled` mỗi 10 giây, `FOR UPDATE SKIP LOCKED`, tối đa 3 lần retry backoff 1m/5m/15m) gom thông tin ticket + `shop diagnostics` + ảnh đính kèm (đọc file local chuyển base64 an toàn nếu `< 4MB`) gọi `POST /internal/v1/triage/ticket` trên `ai-service` → lưu `ai_triage_result`.
- Khi Platform Admin trả lời công khai (`isInternalNote = false`):
  - Chuyển trạng thái (mặc định `WAITING_SHOP` nếu đang `OPEN`/`IN_PROGRESS`) + gửi `ShopNotificationApi` (`SUPPORT_TICKET_REPLIED`) + Email tới người tạo ticket.
- Ghi chú nội bộ (`isInternalNote = true`): chỉ hiển thị trong Platform Admin Console, **tuyệt đối không trả về** trên API phía Shop.

### Flow 2: Storefront Chat + AI Stylist Concierge + Human Handoff
- Khách mở widget trên `/shop/:slug`:
  - Nếu chưa đăng nhập: gọi `POST /v1/storefront/shops/{slug}/chat/conversations` → nhận `conversationId` + `visitorToken` (lưu `localStorage["dx_chat_v1_" + slug]`).
  - Nếu đã đăng nhập: tự liên kết `customer_user_id` và nạp lại hội thoại `OPEN` gần nhất của khách tại shop đó.
- Khách gửi tin nhắn (`body` + tùy chọn tối đa 1 ảnh phong cách upload qua `POST /v1/storefront/shops/{slug}/chat/media`):
  1. Lưu tin nhắn `CUSTOMER`, tăng `unread_for_shop`, phát sự kiện SSE `message.created` tới Shop Inbox & Customer Stream.
  2. Nếu `conversation.aiMode == AI_ACTIVE` AND `shop.aiStylistEnabled == true` AND `aiTurnsUsed < limit` AND `aiServiceEnabled`:
     - Gọi `ai-service` `POST /internal/v1/stylist/reply` (timeout 18s).
     - `ai-service` chạy tối đa 4 vòng Gemini Function Calling tới Spring Boot Internal Tools (`context`, `catalog/search`, `availability/check`, `fitting-slots`, `orders/lookup`).
     - Nhận về `{ replyText, cards[], handoffSuggested, conversationSummary, toolsCalled }`.
     - Lưu tin nhắn `AI_STYLIST` (kèm `structured_cards` đã được backend xác thực thuộc đúng `shopId`), cập nhật `ai_summary` & `ai_turns_used`.
     - Nếu `handoffSuggested == true` → chuyển `ai_mode = HUMAN_HANDOFF` và bắn `ShopNotificationApi` (`CHAT_HANDOFF_REQUESTED`) cho nhân viên shop.
  3. Nếu AI đang ở chế độ `HUMAN_HANDOFF` hoặc bị tắt/lỗi → bắn `ShopNotificationApi` (`CHAT_NEW_CUSTOMER_MESSAGE`) để nhân viên shop vào trả lời.
- Nhân viên shop (`OWNER`/`MANAGER`/`STAFF`) vào `/dashboard/:slug/inbox`:
  - Xem danh sách hội thoại realtime qua SSE, xem `ai_summary`, bấm *"Gợi ý câu trả lời AI"* (Copilot) hoặc tự nhập trả lời.
  - Gửi tin nhắn `SHOP_STAFF` → tự động đặt `ai_mode = HUMAN_HANDOFF` (AI không xen ngang nữa), reset `unread_for_shop = 0`, đẩy SSE tức thì cho khách.

### Flow 3: Shop Financial AI Insights
- Trên `FinancePage`, chủ shop/quản lý bấm **"Phân tích AI kỳ này"** → `POST /v1/shops/{shopId}/reports/ai-insights?from=...&to=...` → Backend tính `ShopAnalyticsResponse` sẵn có rồi gửi sang `ai-service` `/internal/v1/insights/shop` → trả về tóm tắt cấu trúc (không lộ PII khách hàng).

---

## 7. Delivery Phasing (2 Milestones)

- **Milestone 1 (Tasks 1–5):** Schema `V19` + Internal Tool APIs + Python `ai-service` (`triage`, `insights`, `stylist` core) + Support Tickets BE/FE (Shop + Platform Admin) + AI Insights trên `FinancePage`.
- **Milestone 2 (Tasks 6–10):** Storefront Chat + AI Stylist Concierge BE + SSE Broker + Storefront Floating Chat Widget (Rich Product Cards + Image Style Search + Handoff) + Shop Inbox Dashboard + Docker Compose / Nginx Production Packaging & Full Integration Verification.
