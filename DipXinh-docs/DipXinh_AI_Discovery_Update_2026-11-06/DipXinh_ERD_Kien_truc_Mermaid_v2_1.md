# DịpXinh — ERD, kiến trúc & vertical slices (Mermaid, editable) | v2.1 (Kèm Override Lean MVP 06/12/2026)

> **⚠️ OVERRIDE QUAN TRỌNG (06/12/2026 — LEAN MVP KHÔNG QR):** Dự án đã chuyển sang mô hình **Lean MVP**: bỏ `RENTAL_UNITS` gắn QR từng chiếc / `RETURN_BATCHES` / `ALTERATION_REQUESTS` / `DELIVERY_TASKS` / `OPERATIONAL_CONFLICTS` / `DISPUTED`, thay bằng **`RENTAL_STOCK` theo số lượng biến thể × khoảng ngày**, **Tất toán tiền cọc 1 bước trên `RENTAL_ORDERS`**, **giữ `FITTING_APPOINTMENTS` hiển thị khung giờ trống**, **Bán hàng cơ bản** và **3 Role cố định**. Xem kiến trúc thực thi chính thức tại `Codex-plans/DipXinh_Phased_BE_FE_Implementation_Plan.md`.

> **Bổ sung 04/12/2026 — Hiệu chỉnh nghiệp vụ vận hành thực tế (1A–8A):** Cập nhật 8 quy tắc hoàn thiện nghiệp vụ mà vẫn bảo toàn bất biến kiến trúc và **không sửa Flyway V1–V9**: (1A) Hold 2 chặng `AWAITING_TRANSFER` (15p thuê / 30p bán) → `AWAITING_VERIFICATION` theo giờ làm việc shop khi khách đã báo chuyển khoản; (2A) Ngưỡng Hybrid tường minh + quyền `STAFF_REVIEW_HOLD` (60–120p) cho đơn đoàn/phức tạp; (3A) Mốc `pickup_no_show_hours` cho phép Manager/Owner hủy No-Show có log liên hệ để nhả QR; (4A) Hỗ trợ mode tính ngày `ROLLING_24H` / `CALENDAR_SLOT` + ân hạn trả trễ `late_return_grace_minutes` (mặc định 60p) + quyền `WAIVE`; (5A) Số dư cọc khả hoàn trừ thêm `open_incident_exposure`, bổ sung trạng thái `DISPUTED` do Owner/Manager chốt cuối, mở rộng trần/override cọc cho đơn thuê nhóm; (6A) `SaleOrder` dùng chung `customer_profiles` (`user_id` nullable) hỗ trợ khách Walk-in/POS tại quầy, mở đặt `Fitting` nhanh bằng SĐT không bắt tạo mật khẩu, hỗ trợ tạo `Replacement SaleOrder` kế thừa giá snapshot khi đổi size; (7A) Tách phụ kiện đi kèm mặc định dạng checklist khỏi quota QR `T4A`; (8A) Lùi `block_start_at` trên `rental_allocations` khi có `Alteration` và gom các điểm lệch với V1–V9 vào migration tiến `V10+`.
>
> **Bổ sung 06/11/2026:** A02 Smart Outfit Discovery là phạm vi P2 POST-LAUNCH theo yêu cầu cập nhật; các sơ đồ mới chỉ là logic/proposal. V1–V9 không đổi, mọi Core P0/P1 giữ nguyên.
>
> **Baseline chốt 20/10/2026:** sơ đồ LOGIC phục vụ thiết kế; không được nhầm sơ đồ với schema PostgreSQL đã migrate. Dữ liệu được xác nhận trên máy người dùng: Flyway **V1–V9** applied, có kiểm thử constraints thủ công; tính năng API vẫn chưa xây đầy đủ. Các thực thể mới như **SaleOrder, promotion, media, approval, shop slug alias** là **đề xuất cần migration V(next)**, chưa có bằng chứng tồn tại vật lý. Không sửa V1–V9 đã được áp dụng. Nguồn quy tắc: 74 lựa chọn S/R/F/X/T/P/O/N/I/Z trong Handbook v3.0. Các cardinality Mermaid không thay cho `CHECK/UNIQUE/FOREIGN KEY(shop_id,id)`, GiST, authorization, transaction, idempotency và test.

## 1. Tổng quan kiến trúc — API + FE chạy theo vertical slices

```mermaid
flowchart TB
  subgraph CLIENT["Frontend React + TypeScript + Vite (khởi công sau B01 scaffold)"]
    STORE["Customer storefront /shop/:slug (SPA + prerender PUBLIC SEO)"]
    DASH["Shop dashboard"]
    PLATFORM["Platform admin"]
  end
  subgraph BE["Java 21 / Spring Boot Modular Monolith"]
    API["REST /v1, JWT + permissions + typed OpenAPI"]
    DOMAIN["Identity, SaaS, Catalog, Inventory, Pricing, Booking, Operations, Finance, Sales"]
    OUTBOX["Transactional outbox + scheduled worker"]
  end
  STORE --> API
  DASH --> API
  PLATFORM --> API
  API --> DOMAIN
  DOMAIN --> DB[("PostgreSQL: shared DB, tenant-scoped")]
  DOMAIN --> MEDIA["S3-compatible storage adapter (public products / private evidence)"]
  DOMAIN --> OUTBOX
  OUTBOX --> MAIL["Transactional email SMTP/API + in-app"]
  DOMAIN -. "P2 after pilot" .-> AI["Try-On Adapter, consent/quota/private images"]
```

**Quy trình:** `B01` dựng khung BE → `F01` dựng shell/theme/API client song song `B02/B03` → `B03..B12` giao API tới đâu thì `F02/F03/F04` nối màn hình thật tới đó → `B13 + F05` release gates → `R01/R02`. Frontend **KHÔNG chờ B13**. FE UI test bằng API local, không lấy mock data làm bằng chứng tính năng hoàn tất.

**Trạng thái migration đã được người dùng báo chạy trong DB `dipxinh`:**

| Phiên bản | Phạm vi DDL | Trạng thái bằng chứng |
|---|---|---|
| V1 | Extensions | Applied; migration history success theo báo cáo |
| V2 | Identity sessions / refresh tokens | Applied + constraints đã test thủ công |
| V3 | Shops / membership / permission | Applied + cross-shop test thủ công |
| V4 | Catalog / inventory | Applied + constraints test thủ công |
| V5 | Rental booking / allocations | Applied + GiST overlap tests thủ công |
| V6 | Operations / fitting / delivery / return | Applied + constraint tests thủ công |
| V7 | Payment obligations / transactions / deposit movements | Applied + constraint tests thủ công |
| V8 | SaaS plans / subscriptions / invoice | Applied + constraint tests thủ công |
| V9 | Outbox events / notifications | Applied + 7/7 constraints test thủ công |

**Chưa xác nhận:** clean PostgreSQL container apply+validate/upgrade integration test trên CI, các API nghiệp vụ, migration Sales, deployment thực tế. Với logic cần bảng chưa có, làm V(next) *sau khi review schema thật*, không phỏng đoán SQL đã có.

## 1A. Authentication: JWT Access Token + rotating Refresh Token

**Thiết kế mặc định cho React SPA trên cùng origin** (Storefront `/shop/{slug}`, dashboard và API `/v1` qua reverse proxy):

- `accessToken`: JWT ký số, TTL **15 phút** đã chốt, gửi qua `Authorization: Bearer`, giữ trong memory phía client; có `sub`, `sid`, `iss`, `aud`, `iat`, `exp`, `jti`.
- `refreshToken`: chuỗi opaque sinh bằng CSPRNG (ít nhất 256 bit), **không phải access JWT**, lưu trên trình duyệt bằng cookie host-only `HttpOnly; Secure; SameSite=Lax; Path=/v1/auth` (không dùng localStorage). DB chỉ lưu SHA-256 hash của token ngẫu nhiên.
- Mỗi lần refresh: **rotate** refresh token trong transaction, đánh dấu token trước đã dùng, cấp token mới và JWT mới. Khi phát hiện token đã dùng được gửi lại, revoke cả login session/token family. Client cần *single-flight refresh* để tránh nhiều tab/request tự gây replay.
- Session idle mặc định **7 ngày** và hạn tuyệt đối **30 ngày** đã có trong quyết định ADR; phải tuân thủ không vượt `absolute_expires_at`.
- `auth_sessions` là phiên theo từng thiết bị/login; `auth_refresh_tokens` là các token thuộc phiên; logout có thể revoke một phiên hoặc tất cả phiên của user. Tenant permissions được kiểm tra riêng theo `ShopMembership`, không suy ra từ refresh cookie.
- Cookie đi kèm POST refresh/logout => bảo vệ **CSRF**, kiểm tra `Origin`, dùng HTTPS và CORS allowlist. Nếu API tách cross-site trong tương lai, thiết kế lại chính sách cookie/csrf.
- JWT đã phát hành có thể còn hiệu lực sau logout đến `exp` nếu backend **không** check phiên. Để hỗ trợ logout vô hiệu hóa ngay, middleware phải xác minh `sid` session chưa bị revoke trong các API có xác thực.

```mermaid
erDiagram
    APP_USERS ||--o{ AUTH_SESSIONS : logs_in
    AUTH_SESSIONS ||--o{ AUTH_REFRESH_TOKENS : rotates
    AUTH_REFRESH_TOKENS o|--o| AUTH_REFRESH_TOKENS : replaces
    APP_USERS {
      uuid id PK
      string email
      string password_hash
    }
    AUTH_SESSIONS {
      uuid id PK
      uuid user_id FK
      timestamp absolute_expires_at
      timestamp revoked_at
      string revocation_reason
    }
    AUTH_REFRESH_TOKENS {
      uuid id PK
      uuid session_id FK
      string token_hash UK
      uuid parent_token_id FK
      timestamp expires_at
      timestamp used_at
      timestamp revoked_at
      timestamp reuse_detected_at
    }
```

```mermaid
sequenceDiagram
    autonumber
    participant SPA as React Client
    participant API as Spring Security / Auth API
    participant DB as PostgreSQL
    SPA->>API: POST /v1/auth/login (credentials)
    API->>DB: Verify user + create session/token_hash
    API-->>SPA: 200 accessToken JSON + Set-Cookie(refresh HttpOnly)
    SPA->>API: GET /v1/me Authorization: Bearer accessToken
    API-->>SPA: 200 user profile
    Note over SPA,API: accessToken expires
    SPA->>API: POST /v1/auth/refresh (cookie + CSRF)
    API->>DB: Lock session, validate token hash + rotate atomically
    DB-->>API: new refresh token record, old marked used
    API-->>SPA: 200 new accessToken + Set-Cookie(new refresh)
    SPA->>API: POST /v1/auth/logout (cookie + CSRF)
    API->>DB: Revoke current session and active token
    API-->>SPA: 204 + Clear-Cookie
```

**API scope**: `POST /v1/auth/login`, `POST /v1/auth/refresh`, `POST /v1/auth/logout`, `POST /v1/auth/logout-all`, `GET /v1/auth/sessions`, `DELETE /v1/auth/sessions/{sessionId}`, `GET /v1/me`. `login/refresh` trả JWT trong JSON; **không** trả refresh token gốc trong body.

**Verification:** replay rotated token => revoke session; two concurrent refresh requests must not issue two successors; logout current vs all devices; password change disables sessions; expired refresh returns 401; deactivated user/shop membership has no authorization; cookie requires CSRF/Origin; DB never contains raw refresh strings.

---

## 2. ERD — Tenant, sản phẩm và kho

```mermaid
erDiagram
    APP_USERS ||--o{ SHOP_MEMBERSHIPS : participates
    SHOPS ||--o{ SHOP_MEMBERSHIPS : has
    SHOPS ||--o{ PRODUCTS : owns
    SHOP_ROLES ||--o{ SHOP_MEMBERSHIPS : assigned
    PRODUCTS ||--o{ PRODUCT_VARIANTS : has
    PRODUCT_VARIANTS ||--o{ RENTAL_UNITS : serialized
    PRODUCT_VARIANTS ||--o| SALE_STOCK : aggregated
    SHOPS ||--o{ GARMENT_BUNDLES : defines
    GARMENT_BUNDLES ||--o{ BUNDLE_COMPONENTS : contains
    PRODUCT_VARIANTS ||--o{ BUNDLE_COMPONENTS : references

    APP_USERS {
        uuid id PK
        string email
    }
    SHOPS {
        uuid id PK
        string slug UK
    }
    SHOP_MEMBERSHIPS {
        uuid id PK
        uuid shop_id FK
        uuid user_id FK
        uuid role_id FK
    }
    SHOP_ROLES {
        uuid id PK
        uuid shop_id FK
        string code
    }
    PRODUCTS {
        uuid id PK
        uuid shop_id FK
        string sku
    }
    PRODUCT_VARIANTS {
        uuid id PK
        uuid product_id FK
        string size_label
    }
    RENTAL_UNITS {
        uuid id PK
        uuid variant_id FK
        string qr_token UK
    }
    SALE_STOCK {
        uuid variant_id PK
        int quantity_on_hand
    }
    GARMENT_BUNDLES {
        uuid id PK
        uuid shop_id FK
    }
    BUNDLE_COMPONENTS {
        uuid id PK
        uuid bundle_id FK
        uuid variant_id FK
    }
```

## 3. ERD — Booking, giữ chỗ và tính sẵn sàng

```mermaid
erDiagram
    SHOPS ||--o{ RENTAL_ORDERS : owns
    CUSTOMER_PROFILES ||--o{ RENTAL_ORDERS : creates
    RENTAL_ORDERS ||--|{ RENTAL_ORDER_ITEMS : includes
    RENTAL_ORDERS ||--o{ RESERVATION_HOLDS : uses
    RENTAL_ORDER_ITEMS ||--o{ RENTAL_ALLOCATIONS : allocates
    RENTAL_UNITS ||--o{ RENTAL_ALLOCATIONS : assigned
    RESERVATION_HOLDS o|--o{ RENTAL_ALLOCATIONS : holds
    RENTAL_UNITS ||--o{ UNIT_UNAVAILABILITY : blocks
    RENTAL_ORDERS ||--o{ OPERATIONAL_CONFLICTS : flagged

    RENTAL_ORDERS {
        uuid id PK
        uuid shop_id FK
        datetime pickup_at
        datetime return_due_at
        string status
    }
    RENTAL_ORDER_ITEMS {
        uuid id PK
        uuid order_id FK
        uuid variant_id FK
        decimal agreed_unit_price
    }
    RESERVATION_HOLDS {
        uuid id PK
        uuid order_id FK
        string hold_stage
        datetime expires_at
        string status
    }
    RENTAL_ALLOCATIONS {
        uuid id PK
        uuid rental_unit_id FK
        tstzrange booked_window
        string status
    }
    UNIT_UNAVAILABILITY {
        uuid id PK
        uuid rental_unit_id FK
        datetime expected_ready_at
        datetime actual_ready_at
    }
    OPERATIONAL_CONFLICTS {
        uuid id PK
        uuid order_id FK
        uuid rental_unit_id FK
    }
    CUSTOMER_PROFILES {
        uuid id PK
        uuid shop_id FK
    }
    RENTAL_UNITS {
        uuid id PK
        string qr_token
    }
    SHOPS {
        uuid id PK
    }
```

- **EC1.1:** `RENTAL_ALLOCATIONS` gán bộ vật lý QR ngay lúc active hold (`AWAITING_TRANSFER` / `AWAITING_VERIFICATION` / `STAFF_REVIEW_HOLD`) hoặc confirm, không chỉ giữ số lượng. Khi đơn có yêu cầu chỉnh sửa số đo (`Alteration`), `block_start_at = pickup_at - pre_pickup_buffer` để bảo vệ thời gian làm đồ cho thợ (8A).
- **EC2:** `UNIT_UNAVAILABILITY` độc lập với booking allocation để vẫn có thể ghi nhận đồ hỏng bất ngờ chồng một lịch đã xác nhận (hoặc giữ trạng thái tháo chỉ hoàn nguyên `needs_restoration = true` sau khi trả). Hệ thống phát hiện và cảnh báo xung đột thay vì từ chối ghi sự cố.
- `EXCLUDE USING GIST` chỉ áp dụng cho các `RENTAL_ALLOCATIONS` có hiệu lực (`HELD`, `CONFIRMED`).

## 4. ERD — Nhận trả, tài chính, ký quỹ

> **Lưu ý migration:** diagram này hiển thị cả các aggregate logic như `DEPOSIT_ACCOUNTS` và `DEPOSIT_REFUND_REQUESTS`. **Không coi chúng đã tồn tại vật lý trong V7** nếu chưa đối chiếu `information_schema`; phần thiếu phải tạo V(next) với migration có thứ tự và dữ liệu an toàn.

```mermaid
erDiagram
    RENTAL_ORDERS ||--o{ RETURN_BATCHES : returned_in
    RETURN_BATCHES ||--|{ RETURN_BATCH_ITEMS : includes
    RENTAL_ORDERS ||--o{ RENTAL_INCIDENTS : has
    RENTAL_ORDERS ||--o{ PAYMENT_OBLIGATIONS : incurs
    PAYMENT_OBLIGATIONS ||--o{ PAYMENT_TRANSACTIONS : paid_by
    RENTAL_ORDERS ||--o| DEPOSIT_ACCOUNTS : holds
    DEPOSIT_ACCOUNTS ||--o{ DEPOSIT_MOVEMENTS : ledger
    DEPOSIT_ACCOUNTS ||--o{ DEPOSIT_REFUND_REQUESTS : requested
    PAYMENT_TRANSACTIONS o|--o{ DEPOSIT_MOVEMENTS : verified_support

    RENTAL_ORDERS {
        uuid id PK
        uuid shop_id FK
    }
    RETURN_BATCHES {
        uuid id PK
        uuid order_id FK
    }
    RETURN_BATCH_ITEMS {
        uuid id PK
        uuid allocation_id FK
    }
    RENTAL_INCIDENTS {
        uuid id PK
        string incident_type
        string status
        decimal proposed_fee
        decimal final_fee
    }
    PAYMENT_OBLIGATIONS {
        uuid id PK
        string kind
        decimal amount_due
    }
    PAYMENT_TRANSACTIONS {
        uuid id PK
        string status
        decimal amount
        string idempotency_key
    }
    DEPOSIT_ACCOUNTS {
        uuid id PK
        uuid order_id FK
    }
    DEPOSIT_MOVEMENTS {
        uuid id PK
        string movement_type
        decimal signed_amount
    }
    DEPOSIT_REFUND_REQUESTS {
        uuid id PK
        string status
        decimal amount
    }
```

- **E4-A & 5A:** Phí do nhân viên nhập và xác nhận thủ công, không có AI/engine tự quyết trách nhiệm bồi thường. Khi khách phản đối phí sự cố (`DISPUTED` — bổ sung ở migration `V10+`), sau thương lượng trực tiếp Owner/Manager chốt quyết định cuối (`SETTLED` với `final_fee` thỏa thuận kèm chứng từ hoặc `WAIVED`) để đóng sổ quỹ.
- **EC3-B & 5A:** Mặc định hoàn sau đối soát; số dư khả hoàn bắt buộc trừ cả `open_incident_exposure = SUM(COALESCE(final_fee, proposed_fee))` của mọi sự cố chưa đóng (`REPORTED`/`PENDING_SETTLEMENT`/`DISPUTED`) nhằm chống hoàn nhầm phần cọc đang tranh chấp; partial refund phải có permission, reason, reserved amount và idempotency.

## 5. Sequence — Giữ chỗ chống trùng QR

```mermaid
sequenceDiagram
    participant C as Customer
    participant API as BookingController
    participant B as BookingService
    participant DB as PostgreSQL
    C->>API: POST create rental request
    API->>B: validate tenant, policy, availability
    B->>DB: BEGIN; lock candidate unit / related holds
    B->>DB: expire eligible stale holds; insert hold + allocations
    alt no conflicting active allocation
        DB-->>B: commit succeeds
        B-->>C: HELD + expiresAt
    else overlapping QR/time
        DB-->>B: exclusion conflict
        B-->>C: 409 UNIT_SLOT_CONFLICT
    end
```

## 6. Sequence — Hoàn ký quỹ an toàn

```mermaid
sequenceDiagram
    participant Staff
    participant API as Finance API
    participant DB as PostgreSQL
    Staff->>API: Request partial refund amount + reason
    API->>DB: BEGIN; lock deposit account
    API->>DB: Verify collected - refunded - applied - pending reserved - open incident exposure
    alt refundable balance sufficient, authorized
        API->>DB: Insert APPROVED/PENDING refund request (reserve funds)
        DB-->>API: COMMIT
        API-->>Staff: Await manual bank transfer verification
        Staff->>API: Verify actual transfer
        API->>DB: Idempotent payment + REFUND ledger movement
    else insufficient or forbidden
        API-->>Staff: 409 / 403
    end
```

## 7. Tài liệu kỹ thuật gốc

- Spring Boot: https://docs.spring.io/spring-boot/system-requirements.html
- PostgreSQL Range Types/Exclusion: https://www.postgresql.org/docs/18/rangetypes.html
- Spring Modulith Events: https://docs.spring.io/spring-modulith/reference/events.html

- OAuth 2.0 Security Best Current Practice (RFC 9700): https://www.rfc-editor.org/rfc/rfc9700.html

---

## 8. Ma trận quyết định thời gian, giá và tồn kho

| Domain | Bất biến cần triển khai | Mã đã chốt |
|---|---|---|
| Booking horizon | `pickup_at <= now + 180 days`, availability theo `[start,end)` | R1B, Z7A |
| Booking hold & Hybrid | Hold 2 chặng: `AWAITING_TRANSFER` 15p (+1 lần 15p) → báo CK sang `AWAITING_VERIFICATION` theo giờ shop (chống spam báo khống); ca đoàn/sửa đồ có `STAFF_REVIEW_HOLD` 60–120p; expiry never resurrect | R2A, R3A, Z2A, 1A, 2A |
| Booking confirmation & No-Show | Verify advance mặc định 30% trước confirm; quá `pickup_at + pickup_no_show_hours` mà không liên hệ/dời lịch, Manager/Owner được hủy `CANCEL_NO_SHOW` (có log) để nhả QR | R2A, Z1A, O3A, Z4A, 3A |
| Rental pricing | Shop chọn `ROLLING_24H` hoặc `CALENDAR_SLOT`; auto cheapest eligible 1/3/5 days; seasonal multiplier snapshot; buffer ≠ billable rental | R4A, R5A, Z7A, 4A |
| Overdue rental | Ân hạn `late_return_grace_minutes` (mặc định 60p); vượt ân hạn tính 24h blocks ceil sau `return_due_at`, Manager/Owner có quyền `WAIVE` có lý do | Z6A, 4A |
| Availability & Accessories | Serialized QR cho trang phục chính (`T4A`), phụ kiện đi kèm mặc định kiểm theo checklist (`MISSING_ACCESSORY`); có `Alteration` thì lùi `block_start_at` | R6A, O4A, O7A, O8A, T4A, 7A, 8A |
| Sale reservation & Walk-in | Chặng 1 giữ stock 30p chờ báo CK → Chặng 2 chờ đối soát theo giờ shop; `SaleOrder` gắn `customer_profiles` (hỗ trợ Walk-in tại quầy & Storefront login) | S2A, P5A, X3A, X8A, 1A, 6A |
| Promotion & Exchange | Per-variant scheduled promotions (lowest price, no stacking); đổi size/màu qua `SaleReturn` + `Replacement SaleOrder` cho phép kế thừa giá snapshot cũ & cấn trừ tiền hoàn | S1B, S5A, X2A, X3A, 6A |
| Return policies | 7d after handover sale (QC + partial); rental cancel before pickup 48h free by default; late/no-show fee snapshot | S4A, X6A, F1A, Z4A |
| Refund & Deposit Cap | `refundable = collected - applied - refunded - pending_reserved - open_incident_exposure`; chốt `DISPUTED` bởi Owner/Manager; hỗ trợ trần/override cọc đơn đoàn | F3A, F5A, F6A, X1C, Z3A, 5A |
| Operations & Fitting | Fitting mặc định 30p (V10 sửa default DB), đặt nhanh bằng SĐT trên web không bắt login, no-show 15p chỉ nhả ghế thử; QC SLA 24h vs QR buffer 24h | O1A, O2A, O6A, R6A, P5A, 6A, 8A |

## 9. ERD đề xuất bổ sung — SALES & PROMOTIONS (CHƯA MIGRATE)

```mermaid
erDiagram
    SHOPS ||--o{ SALE_CARTS : owns
    APP_USERS ||--o{ SALE_CARTS : shops
    SALE_CARTS ||--o{ SALE_CART_ITEMS : contains
    PRODUCT_VARIANTS ||--o{ SALE_CART_ITEMS : selected
    SHOPS ||--o{ SALE_ORDERS : owns
    CUSTOMER_PROFILES ||--o{ SALE_ORDERS : customer
    SALE_ORDERS ||--|{ SALE_ORDER_ITEMS : includes
    PRODUCT_VARIANTS ||--o{ SALE_ORDER_ITEMS : snapshot
    SALE_ORDERS ||--o{ SALE_STOCK_RESERVATIONS : holds
    PRODUCT_VARIANTS ||--o{ SALE_STOCK_RESERVATIONS : reserves
    SALE_ORDERS ||--o{ SALE_PAYMENTS : settles
    SALE_ORDERS ||--o{ SALE_FULFILMENTS : delivered
    SALE_ORDERS ||--o{ SALE_RETURN_REQUESTS : has
    SALE_RETURN_REQUESTS ||--|{ SALE_RETURN_ITEMS : itemized
    SALE_RETURN_REQUESTS ||--o{ SALE_REFUNDS : creates
    SHOPS ||--o{ SALE_PROMOTIONS : configures
    SALE_PROMOTIONS ||--o{ SALE_PROMOTION_TARGETS : targets
    PRODUCT_VARIANTS ||--o{ SALE_PROMOTION_TARGETS : eligible

    SALE_ORDERS {
      uuid id PK
      uuid shop_id FK
      uuid customer_id FK
      string order_channel
      string order_status
      string payment_status
      string hold_stage
      timestamp placed_at
      timestamp hold_expires_at
      uuid replacement_for_return_id FK
      decimal delivery_fee_snapshot
      decimal total_amount_snapshot
      string idempotency_key UK
    }
    SALE_ORDER_ITEMS {
      uuid id PK
      uuid shop_id FK
      uuid sale_order_id FK
      uuid variant_id FK
      int quantity
      decimal base_price_snapshot
      decimal promotion_discount_snapshot
      decimal unit_price_snapshot
    }
    SALE_CARTS {
      uuid id PK
      uuid shop_id FK
      uuid customer_user_id FK
    }
    SALE_CART_ITEMS {
      uuid id PK
      uuid cart_id FK
      uuid variant_id FK
      int quantity
    }
    SALE_STOCK_RESERVATIONS {
      uuid id PK
      uuid shop_id FK
      uuid sale_order_id FK
      uuid variant_id FK
      int quantity
      string reservation_status
      timestamp expires_at
    }
    SALE_PROMOTIONS {
      uuid id PK
      uuid shop_id FK
      timestamp starts_at
      timestamp ends_at
      string discount_type
      decimal discount_value
      string status
    }
    SALE_PROMOTION_TARGETS {
      uuid id PK
      uuid shop_id FK
      uuid promotion_id FK
      uuid variant_id FK
    }
    SALE_PAYMENTS {
      uuid id PK
      uuid sale_order_id FK
      string status
      decimal amount
      string proof_ref
    }
    SALE_FULFILMENTS {
      uuid id PK
      uuid sale_order_id FK
      timestamp delivered_at
      string delivery_method
    }
    SALE_RETURN_REQUESTS {
      uuid id PK
      uuid sale_order_id FK
      string status
      timestamp requested_at
    }
    SALE_RETURN_ITEMS {
      uuid id PK
      uuid request_id FK
      uuid sale_order_item_id FK
      int quantity
      string qc_decision
    }
    SALE_REFUNDS {
      uuid id PK
      uuid return_request_id FK
      decimal amount
      string transfer_status
    }
```

**Bảo toàn stock & đồng bộ khách hàng (1A, 6A):** `available = on_hand - reserved` không âm; row lock/conditional update theo `(shop_id,variant_id)`, unique idempotency key, order created + reservation atomically. Chặng 1 giữ stock `30 phút` (`AWAITING_TRANSFER`) để khách báo đã chuyển khoản → chuyển sang `AWAITING_VERIFICATION` theo giờ làm việc shop chờ nhân viên đối soát; consuming reservation and immutable inventory movement `OUT` exactly once; cancellation and expiration release once. **Payment late** after hold expiry never reuses old reservation; requires new stock check, manual money reconciliation. `SALE_ORDERS` liên kết `customer_profiles(shop_id, id)` (`user_id` nullable): khách đặt trên Storefront bắt buộc đăng nhập `AppUser`, còn Staff tại quầy (Walk-in / POS) tạo đơn trực tiếp bằng Tên + SĐT. Refund/restock only for approved QC return items; sale return window default 7d from **actual delivery**, partial permitted; đổi size/màu đi qua `SaleReturn` + `Replacement SaleOrder` cho phép kế thừa `unit_price_snapshot` cũ và cấn trừ tiền hoàn.

**Thiết kế migration bắt buộc kiểm trước khi viết:** Kiểm V4 `sale_stock` và `inventory_movements`; hợp nhất reference `payment_transactions` nếu thỏa tenant boundaries, không nhân đôi thu tiền một cách vô lý; chọn mô hình `SALE_PAYMENTS` chỉ như view/link nếu có ledger chung. Sơ đồ thể hiện aggregate *logic* nhằm làm rõ business, không ép phải tạo trùng table nếu tái sử dụng safely.

## 10. ERD đề xuất — RBAC, SaaS / quota và slug redirects (CHƯA MIGRATE PHẦN BỔ SUNG)

```mermaid
erDiagram
    SHOPS ||--o{ SHOP_MEMBERSHIPS : employs
    SHOPS ||--o{ SHOP_INVITATIONS : invites
    SHOPS ||--o{ SHOP_SLUG_ALIASES : aliases
    SHOPS ||--o{ OWNERSHIP_TRANSFERS : records
    SHOP_ROLES ||--o{ ROLE_PERMISSIONS : grants
    SHOPS ||--o{ SHOP_SUBSCRIPTIONS : purchases
    SAAS_PLANS ||--o{ SHOP_SUBSCRIPTIONS : subscribed
    SHOPS ||--o{ QUOTA_POLICY_SNAPSHOTS : applied

    SHOP_INVITATIONS {
      uuid id PK
      uuid shop_id FK
      string email
      string role
      timestamp expires_at
      string status
    }
    SHOP_SLUG_ALIASES {
      uuid id PK
      uuid shop_id FK
      string former_slug UK
      timestamp created_at
    }
    OWNERSHIP_TRANSFERS {
      uuid id PK
      uuid shop_id FK
      uuid from_user_id FK
      uuid to_user_id FK
      string transfer_status
      timestamp approved_at
    }
    ROLE_PERMISSIONS {
      uuid shop_role_id FK
      string permission_code
    }
    SHOP_SUBSCRIPTIONS {
      uuid id PK
      uuid shop_id FK
      uuid plan_id FK
      string subscription_status
      timestamp paid_through_at
      timestamp grace_until_at
    }
    QUOTA_POLICY_SNAPSHOTS {
      uuid id PK
      uuid shop_id FK
      int staff_limit
      int qr_limit
      timestamp effective_at
    }
```

**Trạng thái/logic:** Trial 14 ngày (default 3 staff/50 QR); Starter 5/200; Growth 15/1000 theo decisions cũ. Paid plan expiry **3 ngày grace**. Quota staff gồm active Owner/Manager/Staff trong `shop_memberships` và lời mời còn hiệu lực trong bảng tách riêng `shop_invitations` (do V3 đặt `shop_memberships.user_id NOT NULL`); quota QR (`T4A`) gồm tất cả `RentalUnit` trang phục chính chưa retired (phụ kiện đi kèm mặc định quản lý bằng checklist trên Product/Variant, không đốt quota QR — 7A); downsize không xóa data. Mỗi shop một primary Owner, cần re-auth+consent+audit khi chuyển. Slug alias redirect không cho chiếm lại. `SystemAdmin` platform-scope không tự xem customer private records.

## 11. ERD đề xuất — approval, fulfillment evidence, retention (CHƯA MIGRATE PHẦN BỔ SUNG)

```mermaid
erDiagram
    RENTAL_ORDERS ||--o{ RENTAL_ADVANCE_PAYMENTS : paid_advance
    RENTAL_ORDERS ||--o{ RENTAL_DEPOSIT_POLICIES : snapshots
    RENTAL_INCIDENTS ||--o{ INCIDENT_APPROVALS : reviewed
    RENTAL_ORDERS ||--o{ DEPOSIT_REFUND_APPROVALS : approves
    RENTAL_ORDERS ||--o{ HANDOVER_EVENTS : handover
    HANDOVER_EVENTS ||--o{ HANDOVER_QR_ITEMS : scans
    RENTAL_UNITS ||--o{ HANDOVER_QR_ITEMS : identifies
    DELIVERY_TASKS ||--o{ DELIVERY_FAILURES : retries
    SHOPS ||--o{ MEDIA_ASSETS : owns
    MEDIA_ASSETS ||--o{ MEDIA_RETENTION_POLICIES : governed
    SHOPS ||--o{ SHOP_ALERT_PREFERENCES : configures

    RENTAL_ADVANCE_PAYMENTS {
      uuid id PK
      uuid rental_order_id FK
      decimal rent_advance_amount
      string verification_status
    }
    RENTAL_DEPOSIT_POLICIES {
      uuid id PK
      uuid rental_order_id FK
      string deposit_breakdown_json
      decimal refundable_deposit_total
    }
    INCIDENT_APPROVALS {
      uuid id PK
      uuid incident_id FK
      uuid reviewer_id FK
      string decision
      decimal approved_fee
    }
    DEPOSIT_REFUND_APPROVALS {
      uuid id PK
      uuid order_id FK
      uuid approver_id FK
      decimal amount
      string state
      string reason
    }
    HANDOVER_EVENTS {
      uuid id PK
      uuid order_id FK
      timestamp actual_handover_at
      uuid staff_id FK
      string delivery_method
      string customer_ack_ref
    }
    HANDOVER_QR_ITEMS {
      uuid id PK
      uuid handover_id FK
      uuid rental_unit_id FK
    }
    DELIVERY_FAILURES {
      uuid id PK
      uuid delivery_task_id FK
      string reason
      timestamp failed_at
    }
    MEDIA_ASSETS {
      uuid id PK
      uuid shop_id FK
      string object_key
      string visibility
      string media_kind
      timestamp retention_until
    }
    MEDIA_RETENTION_POLICIES {
      uuid id PK
      uuid media_id FK
      timestamp legal_hold_until
    }
    SHOP_ALERT_PREFERENCES {
      uuid id PK
      uuid shop_id FK
      string event_type
      bool enabled
    }
```

**Không tạo redundant tables:** Các aggregate trên có thể được lưu bằng cột snapshot, audit event hoặc ledger hiện hữu nếu đáp ứng traceability/tenant FK. V7 đã có deposit movements; đừng xem `RENTAL_ADVANCE_PAYMENTS` hoặc `DEPOSIT_REFUND_APPROVALS` là bảng bắt buộc mới mà chưa review DB/Handbook. Phân biệt **proposed/approved/pending/executed** và idempotency; refund trong vòng 48h **tính từ đủ điều kiện quyết toán**, không từ lần trả đầu tiên. Evidence private (12 tháng kể từ đóng case trừ legal hold). Handover scan từng QR và customer acknowledgment; no-show fitting chỉ release fitting capacity, không release QR booking.

## 12. Sequence — Vertical slice triển khai liên tục (KHÔNG CHỜ BACKEND HOÀN THÀNH)

```mermaid
sequenceDiagram
    autonumber
    participant DEV as Solo developer
    participant BE as Spring Boot API
    participant PG as PostgreSQL
    participant FE as React/Vite UI
    participant QA as Local browser tests
    DEV->>BE: B01 scaffold + API contract /v1
    DEV->>FE: F01 shell/theme/client (song song B02)
    DEV->>BE: Implement một use case + tests + OpenAPI
    BE->>PG: Query/transaction/constraints tenant scoped
    DEV->>FE: UI của feature (F02/F03/F04), theo BE contract
    FE->>BE: Gọi API local thật
    QA->>FE: Click/submit/negative/401/403/409/expired cases
    QA->>PG: Đối chiếu DB + idempotency + audit, report test
    DEV->>DEV: Log evidence/status trong Excel task + slice
    Note over DEV,QA: B13/G2 và F05/G3 là gate trước release, không cản FE bắt đầu
```

## 13. Sequence — Sale checkout và chuyển khoản muộn

```mermaid
sequenceDiagram
    autonumber
    participant C as Customer FE
    participant API as Sale API
    participant DB as PostgreSQL
    participant STAFF as Shop Staff
    C->>API: Checkout items (server reprice)
    API->>DB: BEGIN; lock variant stock and reserve 30m (AWAITING_TRANSFER)
    DB-->>API: sale order PENDING_PAYMENT, reservation active
    API-->>C: 30m transfer window / price snapshot
    C->>API: Submit transfer proof/ref within 30m
    API->>DB: Transition hold_stage -> AWAITING_VERIFICATION (shop working-hours SLA)
    STAFF->>API: Verify bank transfer against actual statement
    API->>DB: lock order/reservation; check not expired and not consumed
    alt Payment valid during effective hold
      API->>DB: Mark verified + inventory OUT movement once
      API-->>C: PAID and fulfillment queued
    else Hold expired / funds late
      API->>DB: Keep payment review separate; check new availability atomically
      API-->>STAFF: Manual re-book/refund; never resurrect expired stock reservation
    end
```

## 14. Danh mục task/API cần cập nhật kèm theo sơ đồ

| Thiết kế mới | Backend tasks | Frontend tasks | Test gate |
|---|---|---|---|
| Variant promo, snapshot/cart | B07, B11-01..18 | F02-16, F03-07..10 | S01..S10 |
| 30% advance, QR booking and expiry late | B07-08, B08-05..17, B10 | F02-08/14, F03-04..06 | T01..T12 |
| Manager refund cap + incident approvals | B03-04/09, B10-07..12 | F02-14/15 | T08..T11 |
| Fitting 15m no-show / QC 24h / handover | B09-01..18 | F02-10..13, F03-11 | T05..T07, T13 |
| SaaS paid grace 3d / access preservation | B04-01..10 | F02-17, F04-05 | T14 |
| Waitlist, notifications, evidence media | B05-05, B12-01..15 | F03-12, F02-17 | T15 |
| SEO public prerender, production deployment | F03-14, R01-05/09 | F03 public SEO pages | G3/G4 |

**Điểm quyết định chưa cụ thể:** Giá Starter/Growth thương mại, ngưỡng Manager (Owner cấu hình), tên vendor S3/email, storage provider cost, đơn vị email, retention AI, legal review. Đây là **tham số/config/vendor cần quyết định theo phase**, không phải lý do trì hoãn FE scaffold hoặc Core MVP.


## 15. A02 — AI Smart Outfit Discovery (P2, bổ sung 06/11/2026, CHƯA TRIỂN KHAI)

**Quy tắc kiến trúc:** A02 là tìm kiếm/gợi ý outfit theo câu tiếng Việt trên storefront `/shop/{slug}`; tách biệt `A01` Try-On và `A01-08` size suggestion. Giai đoạn P2 sau pilot. POC bằng fixture trước pilot chỉ phục vụ học tập/portfolio, **không** được coi là production feature hay task Verified.

```mermaid
flowchart TB
    U["Customer: search in /shop/:slug"] --> FE["React TS / storefront"]
    FE --> API["Java Spring Boot /v1: tenant, RBAC, rate limit"]
    API --> INTENT["Python FastAPI: intent parsing + retrieval + ranking"]
    INTENT --> VDB[("Tenant-filtered public catalog search index")]
    INTENT -. "optional LLM / embeddings" .-> LLM["LLM / embedding provider"]
    INTENT -->|"ranked product IDs, reasons (untrusted)"| API
    API --> CAT["Java Catalog: published / shop ownership"]
    API --> PRICE["Java Pricing: quote / snapshots"]
    API --> AVAIL["Java Booking: real QR/time availability"]
    CAT --> DB[("PostgreSQL source of truth")]
    PRICE --> DB
    AVAIL --> DB
    API -->|"verified cards + advisory status"| FE
    API -. "catalog update via existing outbox" .-> IDX["Indexing/reconciliation worker"]
    IDX --> VDB
```

**Quan trọng:** Python không xác nhận tồn kho, tiền, giá, booking hay refund. Java phải recheck `shop_id`, `is_published`, quote và availability (không bảo đảm tới hold/checkout). Fallback từ AI sang tìm kiếm keyword nếu provider lỗi.

### 15.1. Logical data model A02 — future-only, NOT part of Flyway V1–V9

```mermaid
erDiagram
    SHOPS ||--o{ PRODUCTS : owns
    PRODUCTS ||--o| AI_CATALOG_INDEX_STATE : indexed_as
    SHOPS ||--o{ AI_CATALOG_INDEX_STATE : scopes
    SHOPS {
      uuid id PK
      string slug
    }
    PRODUCTS {
      uuid id PK
      uuid shop_id FK
      string title
      bool is_published
    }
    AI_CATALOG_INDEX_STATE {
      uuid id PK
      uuid shop_id FK
      uuid product_id FK
      string source_hash
      string index_version
      string status
      timestamp indexed_at
      timestamp updated_at
    }
```

- `ai_catalog_index_state` là **đề xuất** trạng thái đồng bộ nguồn catalog công khai; phải có `UNIQUE(shop_id, product_id)` và composite FK sang `products(shop_id,id)` nếu triển khai. Dữ liệu embedding/vector nằm ở adapter đã chọn sau khi chốt provider và dimension; không đoán một cấu trúc vector cụ thể.
- Không index thông tin khách hàng, số đo, tài liệu tài chính hay media riêng tư. Khi sản phẩm unpublish/delete phải remove index/mark tombstone; reconciliation kiểm tra drift và idempotency theo source hash/version.
- Không truy vấn trực tiếp `rental_allocations` từ Python để tự tính còn đồ; Java dùng quy tắc allocation, buffer/QC và giá snapshot hiện hành.

### 15.2. Sequence — search intent, verified recommendations, fail-safe

```mermaid
sequenceDiagram
    autonumber
    participant FE as React Storefront
    participant JAVA as Java AI Facade
    participant PY as Python AI Service
    participant IX as Catalog Index
    participant CAT as Java Catalog/Pricing/Booking
    FE->>JAVA: POST /v1/shops/{slug}/ai/outfit-search
    JAVA->>JAVA: Validate shop+rate limit+query/time
    JAVA->>PY: Internal request scoped to shop_id
    PY->>IX: Semantic/hybrid retrieval FILTER shop_id
    alt AI healthy
        IX-->>PY: Candidate product IDs
        PY-->>JAVA: Ranked product IDs + short reasons
    else AI timeout/429/error
        JAVA->>JAVA: Keyword-search fallback
    end
    JAVA->>CAT: Recheck shop, published product, pricing, QR/time
    CAT-->>JAVA: Valid candidates + advisory quote/availability
    JAVA-->>FE: Cards; checkedAt; no promise of stock until hold
```

### 15.3. Contracts, tests and release gates

| Workstream | Proposed contract | Gate |
|---|---|---|
| A02-01..03 | scope, Java/Python contracts, secure FastAPI service | AI04, AI07, AI08 |
| A02-04..06 | index public catalog, parse structured intents, semantic + keyword search | AI04, AI05, AI09, AI12 |
| A02-07..08 | Java authoritative price/availability + React UX | AI06, AI07 |
| A02-09..10 | evaluation/security/latency/feedback and beta decision | AI04–AI12; G7 |

**Migration rule:** create forward-only `V(next)__ai_catalog_index_state.sql` only after checking actual schema, index provider, tenant FKs and applied Flyway history. Never modify V1–V9 or treat this ERD as an applied migration. Keep A01 G6 separate from A02 G7; neither blocks Core gates G1–G5.
