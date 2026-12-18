# DịpXinh — Kế hoạch Triển khai Tinh gọn (Lean MVP: Không QR · Thuê + Thử đồ + Bán)

> **Cập nhật lớn:** `06/12/2026` — **Chốt phạm vi Lean MVP** (cắt bỏ ~60% nghiệp vụ ERP rườm rà, **bỏ hoàn toàn định danh/quét mã QR từng chiếc**, giữ **Lịch hẹn thử đồ hiển thị khung giờ trống**, gom **Tất toán tiền cọc về 1 bước lúc trả đồ**, giữ **Bán hàng cơ bản**).  
> **Cập nhật bổ sung (`16/12/2026` — Hướng 2):** Đã chốt nâng cấp kho thuê sang **Quản lý Từng Chiếc Vật Lý (`rental_units`)** kết hợp đồng bộ `rental_stock` (tái kích hoạt `rental_units` từ `V4` + migration tiến `V16`) để theo dõi chính xác từng chiếc đang cho thuê, đang giặt ủi, bảo trì và lịch trống từng chiếc. Xem kế hoạch chi tiết tại [DipXinh_Rental_Unit_Tracking_Implementation_Plan.md](./DipXinh_Rental_Unit_Tracking_Implementation_Plan.md).
> **Đích phát hành:** Hệ thống SaaS đa cửa hàng (`/shop/{slug}`) gọn nhẹ, thực chiến cho tiệm thời trang Việt Nam 3–15 nhân viên: **Cho thuê theo Số lượng Size/Màu × Khoảng ngày + Đặt lịch thử đồ chọn khung giờ trống + Bán hàng Online/Tại quầy**. *(AI A01/A02 giữ làm phần mở rộng tùy chọn sau khi xong Core).*  
> **Chính sách kiểm thử & DB (đã khóa):**
> - **Phase 0–6:** Không viết thêm automated test mới; chỉ chạy biên dịch/build (`./mvnw -DskipTests package`, `npm run typecheck && npm run build`) và demo thủ công trên trình duyệt + đối chiếu PostgreSQL. Toàn bộ automated test trọng tâm viết ở **Phase 7**.
> - **Database:** Tuyệt đối **không sửa các file migration `V1`–`V9` đã chạy** (các bảng cũ không còn dùng trong Lean MVP như `rental_units`, `return_batches`, `alteration_requests`, `delivery_tasks`, `operational_conflicts` cứ để nguyên trong DB không đụng tới; mọi thay đổi thêm qua **`V10`–`V13`**).

---

## 1. Tóm tắt Toàn bộ Nghiệp vụ Tinh gọn Đã Chốt (`06/12/2026`)

### 1.1. Sơ đồ Luồng Hoạt động Toàn Hệ thống

```mermaid
flowchart LR
  subgraph SHOP["1. Cửa hàng & Sản phẩm"]
    S0["Shop /shop/:slug<br/>3 Role cố định: Owner · Manager · Staff"] --> P["Sản phẩm + Biến thể (Size/Màu)<br/>- Giá thuê cơ bản + Giá ngày thêm + Tiền cọc<br/>- Tồn thuê (rental_stock) & Tồn bán (sale_stock)<br/>- Phụ kiện đi kèm (checklist)"]
  end
  subgraph FITTING["2. Lịch Hẹn Thử Đồ"]
    F1["Khách chọn Ngày -> Xem Khung Giờ Trống<br/>(theo sức chứa phòng thử của shop)"] --> F2["Nhập Tên + SĐT + Mẫu muốn thử<br/>(Không giữ tồn kho thuê)"]
  end
  subgraph RENT["3. Luồng Cho Thuê (Không QR)"]
    R1["Chọn Size + Ngày nhận/trả<br/>Check: Tồn thuê trống >= Số lượng đặt"] --> R2["Đặt giữ chỗ & CK cọc 30%<br/>(hoặc Staff tạo đơn tại quầy)"]
    R2 --> R3["Shop xác nhận đã nhận tiền -> CONFIRMED"]
    R3 --> R4["Giao đồ: Thu 70% còn lại + Tiền cọc<br/>Tick checklist phụ kiện -> IN_PROGRESS"]
    R4 --> R5["Trả đồ & Tất toán 1 bước:<br/>Hoàn cọc = Cọc - Phí trễ - Phí hỏng<br/>-> COMPLETED (+24h đệm giặt ủi)"]
  end
  subgraph SALE["4. Luồng Bán Hàng Cơ Bản"]
    B1["Giỏ hàng -> Đặt mua CK<br/>(hoặc Bán nhanh POS tại quầy)"] --> B2["Shop xác nhận tiền -> Trừ sale_stock"]
    B2 --> B3["Giao hàng -> COMPLETED"]
  end
  P --> FITTING
  P --> RENT
  P --> SALE
```

### 1.2. Bảng Quy tắc Nghiệp vụ Cốt lõi (Nguồn sự thật duy nhất khi code)

| Mảng | Quy tắc đã chốt (Lean MVP) | Những phần rườm rà ĐÃ CẮT BỎ |
|---|---|---|
| **1. Tài khoản, Phân quyền & SaaS** | - Đăng ký có **xác minh email** (`/verify-email?token=...`, chặn login tới khi kích hoạt kèm gửi lại link); Đăng nhập bằng JWT `15 phút` (RAM) + Refresh Cookie `HttpOnly` xoay vòng (`idle 7 ngày`, `absolute 30 ngày`, chống replay); Đăng xuất 1 thiết bị / mọi thiết bị; Đổi & Quên mật khẩu (`/reset-password?token=...`) lưu hash token trong DB.<br/>- Khởi tạo tài khoản `PlatformAdmin` trên production qua **Env Bootstrap** (`PLATFORM_ADMIN_BOOTSTRAP_EMAIL` / `PLATFORM_ADMIN_BOOTSTRAP_PASSWORD` — `DataInitializer` chỉ chạy ở `dev`/`local`).<br/>- Mở shop `/shop/{slug}`, mời nhân viên qua email kèm link kích hoạt (`/invitations/accept?token=...`) với **3 Role cố định (`OWNER`, `MANAGER`, `STAFF`)**.<br/>- Mỗi shop có giới hạn gói cơ bản (`staff_limit`, `product_limit`), trạng thái `ACTIVE / SUSPENDED` cho `PlatformAdmin` bật/tắt; đồng thời `PlatformAdmin` có quyền quản lý người dùng (xác minh email thủ công, khóa/mở khóa, buộc đăng xuất), CRUD gói dịch vụ (`saas_plans`), gia hạn ngày dùng (`shop_subscriptions`), gửi thông báo sàn (`IN_APP`) và test gửi Email SMTP *(chi tiết tại `DipXinh_Platform_Admin_Expansion_Plan.md`)*. | - Bỏ bật/tắt từng permission lẻ (`role_permissions` động).<br/>- Bỏ chuyển nhượng Owner 2 bước.<br/>- Bỏ đổi `slug` kèm bảng redirect lịch sử.<br/>- Bỏ hóa đơn SaaS & cổng thanh toán tự động, Impersonation (đăng nhập hộ), Feature Flags. |
| **2. Sản phẩm & Tồn kho (Không QR)** | - Danh mục → Sản phẩm (`supports_rental`, `supports_sale`, `is_published`, checklist `included_accessories` như quần lụa, mấn) → Biến thể (`size_label`, `color_label`, số đo cm).<br/>- **Tồn kho thuê (`rental_stock`):** Quản lý theo số lượng biến thể (`quantity_total`, `quantity_maintenance` → số chiếc dùng được = `quantity_total - quantity_maintenance`).<br/>- **Tồn kho bán (`sale_stock`):** `quantity_on_hand`, `quantity_reserved`. Mọi lần nhập/chỉnh kho ghi `inventory_movements`. | - **Bỏ hẳn `RentalUnit` gắn mã QR từng chiếc**, in tem QR, quét camera QR, đổi QR nguyên tử, chuyển đổi QR sang bán.<br/>- Bỏ Combo động (`GarmentBundle`) và Import CSV. |
| **3. Định giá Trực tiếp** | - Khai báo trực tiếp trên biến thể:<br/>  • **Thuê:** `rental_base_price` (cho gói `rental_base_days`, mặc định 1 ngày), `rental_extra_day_price`, `security_deposit_amount`.<br/>  • **Bán:** `sale_price` (và `compare_at_sale_price` gạch ngang tùy chọn).<br/>- Lưu snapshot đơn giá và tiền cọc vào đơn ngay lúc tạo để sửa giá sau này không ảnh hưởng đơn cũ. | - Bỏ bảng chính sách giá JSONB đa phiên bản, hệ số mùa cao điểm tự động, thuật toán so gói 1/3/5 ngày chồng chéo. |
| **4. Đặt Thuê & Giữ Chỗ** | - **Thuật toán chống đặt lố không cần QR:** Mỗi đơn thuê chiếm khoảng `[pickup_at, return_due_at + buffer_hours)` (mặc định `+24h` giặt ủi; khi trả đồ nhân viên bấm *Đã giặt xong* thì giải phóng sớm về thời điểm hiện tại). Khi đặt `qty` chiếc của `variant_id`, khóa dòng `rental_stock(shop_id, variant_id)` `FOR UPDATE`, giải phóng các đơn giữ chỗ đã hết hạn, kiểm tra tổng số lượng đặt trùng cao nhất trong khoảng đó `+ qty <= (quantity_total - quantity_maintenance)`.<br/>- **Khách đặt trên Web (bắt buộc login):** Giữ chỗ tạm `15 phút` để khách chuyển khoản cọc trước `30%` tiền thuê & bấm *"Tôi đã chuyển khoản"* (kèm mã GD/ảnh) → bảo lưu chờ nhân viên đối soát sao kê xác nhận sang `CONFIRMED`.<br/>- **Đơn tại Quầy / Zalo (Walk-in):** Nhân viên nhập Tên + SĐT (`customer_profiles`), chọn mẫu/size/ngày, ghi chú số đo/sửa đồ (`alteration_note`) và địa chỉ/phí ship nếu giao tận nơi, xác nhận ngay.<br/>- Hủy trước `48h` miễn phí hủy; hủy sát giờ hoặc quá hẹn nhận không tới (`No-Show`) nhân viên hủy đơn (`CANCELLED`, nhả tồn thuê) và giữ lại cọc đặt trước theo quy định shop. | - Bỏ nhánh `PENDING_REVIEW` / `STAFF_REVIEW_HOLD`.<br/>- Bỏ nút gia hạn hold `+15p`.<br/>- Bỏ bảng lịch sử sửa hợp đồng `OrderAmendment`.<br/>- Bỏ `Waitlist` tự động báo tin. |
| **5. Giao – Trả Đồ & Tất Toán Cọc 1 Bước** | - **Giao đồ (`CONFIRMED → IN_PROGRESS`):** Chỉ cho phép bấm Giao khi đã xác nhận thu đủ `70%` tiền thuê còn lại + `100%` tiền cọc thế chân; nhân viên tick xác nhận checklist phụ kiện đi kèm.<br/>- **Trả đồ & Tất toán 1 bước (`IN_PROGRESS → COMPLETED`):** Khi khách mang trả, nhân viên tick kiểm phụ kiện, nhập `Phí trả trễ` (miễn phí nếu trễ trong khung ân hạn mặc định `60 phút`) + `Phí đền bù hư hỏng/mất phụ kiện` (nếu có). Hệ thống tính ngay:<br/>  `Tiền hoàn cọc = max(0, Tiền cọc đã thu − Phí trễ − Phí hỏng)` (hoặc tiền khách cần đóng bù nếu phí > cọc).<br/>  Nhân viên chuyển khoản/trả tiền mặt xong bấm **Xác nhận hoàn cọc & Đóng đơn (`COMPLETED`)**. | - Bỏ trả đồ lắt nhắt nhiều đợt (`ReturnBatch`).<br/>- Bỏ hàng đợi xung đột `operational_conflicts`.<br/>- Bỏ phân hệ quản lý thợ may `Alteration` và phân hệ điều vận `DeliveryTask`.<br/>- Bỏ hoàn cọc sớm một phần giữa kỳ, trần duyệt Manager (`X1C`) và khiếu nại `DISPUTED` nhiều vòng. |
| **6. Lịch Hẹn Thử Đồ (`Fitting`)** | - Shop cấu hình thời lượng mỗi ca thử (`slot_minutes`, mặc định `30` hoặc `60` phút), sức chứa tối đa mỗi khung giờ (`capacity`, ví dụ `2` khách cùng lúc) và khung giờ mở cửa (`09:00–21:00`).<br/>- **Trên Storefront:** Khách chọn **Ngày muốn thử** → hệ thống trả về **danh sách các khung giờ trong ngày kèm số chỗ còn trống** → khách chọn khung giờ trống + nhập **Họ tên, SĐT, chọn các mẫu muốn thử & ghi chú** (không cần đăng nhập, có rate-limit chống spam, **không khóa tồn kho thuê**).<br/>- **Trên Dashboard:** Nhân viên xem lịch hẹn theo ngày, đánh dấu *Đã đến / Hủy / Không đến* và có thể bấm *Tạo đơn thuê tại quầy* điền sẵn thông tin khách từ lịch thử. | - Không khóa tồn kho đồ thuê từ lịch thử. |
| **7. Bán Hàng Cơ Bản (`Sales`)** | - Giỏ hàng lưu theo từng `shopSlug` (không giữ kho ở giỏ).<br/>- **Đặt mua trên Web (login) hoặc Bán tại Quầy (POS):** Giữ tồn `sale_stock` (`quantity_reserved`) chờ khách báo chuyển khoản trong `30 phút` → nhân viên xác nhận đã nhận tiền (`PAID`) thì trừ `quantity_on_hand` đúng 1 lần → bấm Giao hàng → `COMPLETED`. | - Bỏ chiến dịch khuyến mãi hẹn giờ phức tạp.<br/>- Bỏ quy trình đổi/trả hàng bán một phần tự động trên web (xử lý thủ công qua Hủy/Điều chỉnh kho tại tiệm). |

---

## 2. Hiện trạng Source Code & Quy hoạch Migration `V10`–`V13`

### 2.1. Những gì Đã Có Sẵn trong Repo (Kế thừa 100%, không viết lại)

- **Backend (`backend/`):**
  - Đã có Flyway `V1`–`V9`, `DipXinhException` hierarchy, `GlobalExceptionHandler`, `CorrelationIdFilter`, `MoneyUtils`, `TimeConfig`, `OpenApiConfig`.
  - Đã có `AuthController` (`login`, `register`, `refresh`, `logout`), `MeController` (`/v1/me`, `/v1/me/shops`), `ShopController` (`POST /v1/shops`, `GET /v1/storefront/shops/{slug}`), `JwtTokenService`, `JwtAuthenticationFilter`.
  - Đã có `Category`, `Product`, `ProductVariant`, `ProductService` và `SaleStock` entity.
- **Frontend (`frontend/` — nhánh `LongTH_FE`):**
  - Đã hoàn thành trọn vẹn **`RD-01 → RD-06`**: Design System *"Modern Atelier Precision"*, bộ UI primitives (`Dialog`, `Drawer`, `PopoverMenu`, `DataTable`, `Tabs`, `MoneyInput`...), cô lập `devtools/`, Lazy Router 4 cổng, `domains/auth` + `domains/tenant`, cụm trang Auth và `ShopDashboardLayout` 6 phân hệ.

### 2.2. Quy hoạch 5 Migration Tiến Gọn Nhẹ (`V10` → `V14`)

| Version | Phase | Tên file migration | Nội dung DDL chính (Không sửa `V1–V9`) |
|---|---|---|---|
| **`V10`** | Phase 2 | `V10__lean_tenant_invitations_and_settings.sql` | Tạo bảng `shop_invitations` (`shop_id`, `email`, `role_code`, `token_hash`, `status`, `expires_at` — vì `V3` đặt `shop_memberships.user_id NOT NULL`); thêm vào `shop_settings`: `business_hours jsonb` (`{"open":"09:00","close":"21:00"}`), `bank_account_info jsonb`, `post_return_buffer_hours int DEFAULT 24`, `late_return_grace_minutes int DEFAULT 60`, `shipping_fee numeric(14,2) DEFAULT 0`, `free_shipping_threshold numeric(14,2)`; đổi default `fitting_policies.slot_minutes` về `30`, `capacity` mặc định `2`. |
| **`V11`** | Phase 3 | `V11__lean_catalog_pricing_and_rental_stock.sql` | Bổ sung cột giá trực tiếp lên `product_variants`: `rental_base_price`, `rental_base_days DEFAULT 1`, `rental_extra_day_price`, `security_deposit_amount`, `sale_price`, `compare_at_sale_price`; thêm `included_accessories jsonb DEFAULT '[]'` và `images jsonb DEFAULT '[]'` (hoặc bảng `media_assets` gọn) vào `products`; tạo bảng **`rental_stock(shop_id, variant_id, quantity_total, quantity_maintenance, version, PRIMARY KEY(shop_id, variant_id))`**. |
| **`V12`** | Phase 4 | `V12__lean_rental_order_lifecycle.sql` | Mở rộng `rental_orders` để xử lý trọn gói trên đơn không cần bảng phụ rườm rà: `order_channel` (`STOREFRONT` / `IN_STORE_POS`), `hold_stage` (`AWAITING_TRANSFER` / `AWAITING_VERIFICATION` / `CONFIRMED` / `RELEASED`), `hold_expires_at`, `transfer_proof_ref`, `block_end_at timestamptz` (mặc định `return_due_at + buffer`, cập nhật khi giặt xong sớm), `delivery_address text`, `delivery_fee numeric(14,2) DEFAULT 0`, `alteration_note text`, `accessories_checklist jsonb DEFAULT '[]'`, `deposit_required numeric(14,2) DEFAULT 0`, `advance_paid numeric(14,2) DEFAULT 0`, `rental_paid numeric(14,2) DEFAULT 0`, `deposit_collected numeric(14,2) DEFAULT 0`, `late_fee numeric(14,2) DEFAULT 0`, `damage_fee numeric(14,2) DEFAULT 0`, `deposit_refunded numeric(14,2) DEFAULT 0`, `settlement_note text`, `handed_over_at timestamptz`, `returned_at timestamptz`, `settled_at timestamptz`, `idempotency_key varchar(120)`. |
| **`V13`** | Phase 6 | `V13__lean_sales_orders.sql` | Tạo bộ bảng bán hàng gọn nhẹ: `sale_orders` (liên kết `customer_profiles(shop_id, id)`, `order_channel`, `order_status`, `payment_status`, `hold_expires_at`, `transfer_proof_ref`, `delivery_address`, `delivery_fee`, `total_amount`, `idempotency_key`), `sale_order_items` (`variant_id`, `quantity`, `unit_price_snapshot`), `sale_idempotency_keys`. *(Giỏ hàng lưu theo `shopSlug` trên client).* |
| **`V14`** | Phase 8 | `V14__email_verification_tokens_and_idempotency_scope.sql` | Thêm `email_verified_at timestamptz` trên `app_users` (backfill user cũ); tạo `user_action_tokens` (`EMAIL_VERIFY`, `PASSWORD_RESET`) lưu SHA-256 hash bền vững trong DB thay cho map trong RAM; thêm `actor_user_id` & `target_order_id` lên `order_idempotency_keys` & `sale_idempotency_keys` để chặn rò PII và replay nhầm đơn. |

---

## 3. Lộ trình Thực thi Chi tiết theo 8 Phase Gọn Nhẹ (`Phase 0` → `Phase 7`)

```mermaid
flowchart TD
    P01["Phase 0 & 1: Khóa nền Shared & Hoàn tất Auth Session (Đang 75%)"] --> P2["Phase 2: Tenant, 3 Role Cố định & Gói Cơ bản (V10)"]
    P2 --> P3["Phase 3: Sản phẩm, Giá Trực tiếp & Kho Số lượng Không QR (V11)"]
    P3 --> P4["Phase 4: Đặt Thuê Số lượng, Giao – Trả & Tất Toán Cọc 1 Bước (V12)"]
    P3 --> P5["Phase 5: Lịch Hẹn Thử Đồ Hiển thị Khung Giờ Trống (V6 sẵn có)"]
    P4 --> P6["Phase 6: Giỏ hàng, Bán Hàng Cơ bản & Thống kê Doanh thu (V13)"]
    P5 --> P6
    P6 --> P7["Phase 7: Automated Tests Trọng tâm & Docker Pilot"]
    P7 --> P8["Phase 8: Production Hardening, Admin Bootstrap, SMTP Email & 100% Clean FE (V14)"]
```

---

### Phase 0 & Phase 1 — Khóa gọn Nền tảng & Đóng trọn Auth Session

- **Mục tiêu:** Chốt sạch các file đang sửa dở trong working tree và hoàn thiện nốt 25% còn lại của Auth để nối khít với `domains/auth` (đã làm xong ở `RD-05`).
- **Công việc Backend:**
  1. Kiểm tra biên dịch sạch các file đang mở (`shared/exception/*`, `GlobalExceptionHandler`, `CorrelationIdFilter`, `MoneyUtils`, `TimeConfig`, `application.yaml`); mở rộng `CORS_ALLOWED_ORIGINS` hỗ trợ cổng Vite dev (`http://localhost:5173`).
  2. Sửa `AuthService.login()` dùng `Clock` và đọc đúng cấu hình `idle-days: 7` (cho `auth_refresh_tokens.expires_at`) và `absolute-days: 30` (cho `auth_sessions.absolute_expires_at`) từ `application.yaml`.
  3. Bổ sung kiểm tra `Origin` trên `POST /v1/auth/refresh` & `/logout`; thêm `POST /v1/auth/logout-all`, `GET /v1/auth/sessions`, `DELETE /v1/auth/sessions/{id}`, và `POST /v1/auth/change-password` + `forgot-password`/`reset-password` cơ bản (in link dev ra console/log khi chạy local).
- **Công việc Frontend:** Kiểm tra `client.ts` (khóa single-flight refresh) nối chạy thật đăng ký → đăng nhập → F5 giữ phiên → đăng xuất trên trình duyệt.
- **Gate kiểm chứng:** `./mvnw -DskipTests compile` & `npm --prefix frontend run typecheck` xanh; login/refresh/logout chạy thật với PostgreSQL.

---

### Phase 2 — Cửa hàng, 3 Role Cố định (`Owner / Manager / Staff`) & Gói Cơ bản

- **Migration:** Tạo `V10__lean_tenant_invitations_and_settings.sql`.
- **Công việc Backend (`identity` + `saas`):**
  1. Nâng cấp `ShopService.createShop()` trong 1 transaction tạo đủ: `shops` + 3 `shop_roles` cố định (`OWNER`, `MANAGER`, `STAFF`) + `shop_memberships(OWNER, ACTIVE)` + `shop_settings` + `fitting_policies(slot_minutes=30, capacity=2)` + `shop_subscriptions(ACTIVE/TRIALING)` với hạn mức cơ bản.
  2. Sửa `GET /v1/me/shops` lấy toàn bộ cửa hàng mà user có `shop_memberships(ACTIVE)` kèm `roleCode` (để cả Manager và Staff thấy shop mình làm việc).
  3. Tạo `TenantGuard` dùng chung: kiểm tra user thuộc `shopId` và kiểm tra quyền cứng theo 3 mức (`OWNER` toàn quyền; `MANAGER` quản lý vận hành/kho/tài chính/nhân viên thường; `STAFF` tác nghiệp đơn/giao nhận/lịch thử, không sửa cài đặt shop và không xem báo cáo tổng doanh thu).
  4. API Nhân sự & Cài đặt: `GET/POST/DELETE /v1/shops/{shopId}/invitations`, `POST /v1/invitations/accept`, `PATCH /v1/shops/{shopId}/members/{id}` (vô hiệu hóa nhân viên), `GET/PUT /v1/shops/{shopId}/settings`.
  5. API Platform Admin tối giản: `GET /v1/platform/shops`, `POST /v1/platform/shops/{shopId}/status` (`ACTIVE` / `SUSPENDED`).
- **Song hành Frontend:** Nối thật `CreateShopDialog`, `ShopSelectorPage`, `DashboardSidebar` (hiển thị hạn mức nhân viên/sản phẩm thay vì quota QR) và trang Nhân sự / Cài đặt Shop (`RD-09`).
- **Gate kiểm chứng:** Tạo shop mới → mời 1 Manager & 1 Staff → đăng nhập bằng Staff xác nhận vào được shop đó nhưng bị chặn `403` nếu gọi API sửa cấu hình shop hoặc truy cập dữ liệu shop khác.

---

### Phase 3 — Danh mục Sản phẩm, Định giá Trực tiếp & Kho Số lượng (Không QR)

- **Migration:** Tạo `V11__lean_catalog_pricing_and_rental_stock.sql`.
- **Công việc Backend (`catalog` + `inventory`):**
  1. Hoàn thiện CRUD `Category` (`/v1/shops/{shopId}/categories`) và `Product` + `ProductVariant` (`/v1/shops/{shopId}/products`): lưu trực tiếp bộ giá (`rental_base_price`, `rental_base_days`, `rental_extra_day_price`, `security_deposit_amount`, `sale_price`), danh sách ảnh và checklist phụ kiện đi kèm (`included_accessories`).
  2. Upload ảnh sản phẩm (`POST /v1/shops/{shopId}/media/upload` — lưu local disk phục vụ tĩnh `/uploads/...` khi dev và S3-compatible khi lên prod).
  3. **Quản lý Kho Số lượng 2 bên (`rental_stock` & `sale_stock`):**
     - `GET /v1/shops/{shopId}/inventory`: trả bảng tồn kho thuê (`quantity_total`, `quantity_maintenance`, `usable_qty`) và tồn kho bán (`quantity_on_hand`, `quantity_reserved`, `available_qty`) theo từng biến thể.
     - `POST /v1/shops/{shopId}/variants/{variantId}/rental-stock/adjust` (nhập thêm đồ thuê, giảm thanh lý, hoặc đánh dấu số chiếc đang hỏng/bảo trì `quantity_maintenance`) & `POST .../sale-stock/adjust` (nhập/kiểm kê hàng bán) — có `SELECT FOR UPDATE` và lưu lịch sử `inventory_movements`.
  4. **Public Storefront Catalog & Kiểm tra Tồn Thuê Trống:**
     - `GET /v1/storefront/shops/{slug}/products` & `GET .../products/{id}` (chỉ trả `is_published = true`).
     - `GET /v1/storefront/shops/{slug}/products/{id}/rental-availability?pickupAt=...&returnDueAt=...`: tính cho từng biến thể Size/Màu còn **bao nhiêu chiếc trống** trong khoảng ngày đó kèm **báo giá thuê chi tiết** (`số ngày thuê`, `tiền thuê`, `cọc đặt trước 30%`, `tiền cọc thế chân`).
- **Song hành Frontend:** `InventoryPage` gọn 3 tab (`Sản phẩm & Bảng giá` · `Tồn kho Cho thuê` · `Tồn kho Bán` — `RD-08`) và Storefront Duyệt & Chi tiết sản phẩm (`RD-10`).
- **Gate kiểm chứng:** Tạo mẫu áo dài (Size S: 3 chiếc thuê, giá 300k/ngày, thêm ngày +100k, cọc 500k, phụ kiện `1 Quần + 1 Mấn`) → lên Storefront chọn ngày thấy báo còn `3 chiếc trống` và tính đúng tiền thuê + tiền cọc.

---

### Phase 4 — Đặt Thuê Theo Số lượng, Giao – Trả & Tất Toán Tiền cọc 1 Bước

- **Migration:** Tạo `V12__lean_rental_order_lifecycle.sql`.
- **Công việc Backend (`booking` + `finance` gọn):**
  1. **Tạo Đơn Thuê Chống Đặt Lố (`RentalBookingService`):**
     - Sắp xếp các `variant_id` trong đơn theo thứ tự tăng dần UUID → `SELECT ... FROM rental_stock WHERE shop_id = :shopId AND variant_id = :variantId FOR UPDATE`.
     - Giải phóng các đơn `PENDING_PAYMENT` (`AWAITING_TRANSFER`) đã quá `hold_expires_at` (`15 phút`).
     - Tính lượng đặt trùng cao nhất (`peakBookedQty`) của từng biến thể trong khoảng `[pickup_at, return_due_at + post_return_buffer_hours)`: nếu `peakBookedQty + reqQty > (quantity_total - quantity_maintenance)` → trả `409 INSUFFICIENT_RENTAL_STOCK`.
     - Hỗ trợ cả **Khách đặt trên Storefront** (`POST /v1/storefront/shops/{slug}/rental-orders` → giữ chỗ 15p để khách báo chuyển khoản `POST /v1/me/rental-orders/{id}/report-transfer` chuyển sang `AWAITING_VERIFICATION`) và **Nhân viên tạo đơn tại Quầy/Zalo** (`POST /v1/shops/{shopId}/rental-orders/walk-in` → tìm/tạo `customer_profiles` bằng Tên + SĐT, có thể xác nhận thu cọc ngay).
  2. **Xác nhận Cọc & Hủy Đơn (`CONFIRMED` / `CANCELLED`):**
     - `POST /v1/shops/{shopId}/rental-orders/{id}/confirm-advance`: nhân viên xác nhận đã nhận khoản đặt trước (30%) → ghi dòng thu tiền `payment_transactions` và chuyển đơn sang `CONFIRMED`.
     - `POST .../cancel`: hủy đơn (hủy trước 48h hoàn tiền đặt trước; hủy sát giờ hoặc khách quá hẹn không đến nhận đồ thì nhân viên hủy nhả lịch thuê ngay).
  3. **Giao Đồ (`CONFIRMED → IN_PROGRESS`):**
     - `POST /v1/shops/{shopId}/rental-orders/{id}/handover`: ghi nhận thu đủ phần tiền thuê còn lại (`70%`) + `100%` tiền cọc thế chân (`deposit_collected`), lưu trạng thái tick `accessories_checklist` và chuyển đơn sang `IN_PROGRESS`.
  4. **Trả Đồ & Tất Toán Tiền Cọc 1 Bước (`IN_PROGRESS → COMPLETED`):**
     - `POST /v1/shops/{shopId}/rental-orders/{id}/return-and-settle`: nhân viên tick kiểm phụ kiện trả về, nhập `late_fee` (server gợi ý `0đ` nếu trễ `<= late_return_grace_minutes` 60 phút, vượt ngưỡng gợi ý theo số ngày trễ × `rental_extra_day_price`, cho phép nhân viên chỉnh/miễn) và `damage_fee` + `settlement_note`.
     - Hệ thống tính chính xác `deposit_refunded = max(0, deposit_collected - late_fee - damage_fee)`, ghi nhận giao dịch hoàn cọc và chuyển đơn sang `COMPLETED` (giữ `block_end_at = now + post_return_buffer_hours` cho giặt ủi; kèm nút phụ `POST .../release-buffer-early` nếu giặt xong sớm muốn mở kho ngay).
- **Song hành Frontend:** `TodayDeskPage`, `OrdersPage`, `RentalOrderDetailDrawer` (tích hợp nút Xác nhận cọc → Giao đồ → Trả đồ & Tất toán 1 bước), `WalkInPosDrawer` (`RD-07`) và `RentCheckoutPage` + `CustomerOrdersPage` trên Storefront (`RD-11`).
- **Gate kiểm chứng:** Chạy khép kín 1 vòng: Khách đặt 2 bộ Size S (tổng kho có 3 bộ) → khách thứ 2 cố đặt thêm 2 bộ cùng ngày bị báo chỉ còn 1 bộ (`409`) → Shop duyệt cọc 30% → Khách nhận đồ đóng nốt 70% + cọc 1 triệu → Khách trả đồ thiếu 1 chiếc mấn phạt 50k → Hệ thống tính hoàn cọc `950.000đ` → Bấm xác nhận hoàn cọc đóng đơn `COMPLETED`!

---

### Phase 5 — Lịch Hẹn Thử Đồ Hiển Thị Khung Giờ Trống (`Fitting`)

- **Migration:** Dùng thẳng các bảng đã có trong `V6` (`fitting_policies`, `fitting_appointments`, `fitting_items`) + default đã chỉnh ở `V10`.
- **Công việc Backend (`operations` gọn):**
  1. **API Khung Giờ Trống cho Khách chọn (`GET /v1/storefront/shops/{slug}/fitting-slots?date=YYYY-MM-DD`):**
     - Dựa trên giờ mở cửa (`business_hours` trong `shop_settings`), thời lượng mỗi ca (`slot_minutes`, ví dụ 30 hoặc 60 phút) và sức chứa tối đa (`capacity`, ví dụ 2 khách/ca), chia ngày được chọn thành danh sách các khung giờ (ví dụ `09:00–09:30`, `09:30–10:00`...).
     - Đếm số lịch hẹn đang hiệu lực (`PENDING`, `CONFIRMED`) trong từng khung giờ → trả về danh sách trực quan `[{ startsAt, endsAt, capacity, bookedCount, remainingSeats, isAvailable }]` (ẩn hoặc khóa các khung giờ đã qua trong ngày hôm nay và các khung `remainingSeats == 0`).
  2. **API Đặt Lịch Thử Đồ Nhanh (`POST /v1/storefront/shops/{slug}/fitting-appointments`):**
     - Nhận `startsAt`, `customerName`, `customerPhone`, `customerEmail` (tùy chọn), `variantIds` (các mẫu khách muốn thử) và `notes` (không bắt buộc đăng nhập, có giới hạn số lần đặt theo SĐT/IP chống spam).
     - Trong transaction: khóa dòng `fitting_policies` của shop `FOR UPDATE`, kiểm tra lại `bookedCount < capacity` (nếu vừa bị người khác đặt đầy chỗ cuối thì trả `409 FITTING_SLOT_FULL` để UI làm mới danh sách giờ trống), tạo/cập nhật `customer_profiles` và lưu `fitting_appointments` + `fitting_items` (**không trừ hay khóa `rental_stock`**).
  3. **API Quản lý Lịch Thử trên Dashboard (`GET /v1/shops/{shopId}/fitting-appointments?date=...`, `PATCH .../{id}/status`):**
     - Nhân viên xem danh sách khách hẹn thử theo ngày/tuần, chuyển trạng thái (`CONFIRMED` → `COMPLETED` / `NO_SHOW` / `CANCELLED` — khi hủy hoặc `NO_SHOW` thì chỗ trống tự động mở lại ngay trên Storefront!).
- **Song hành Frontend:** Trang Đặt lịch thử đồ chọn khung giờ trống trên Storefront (`FittingBookingPage` — `RD-11`) và Tab Lịch hẹn thử đồ + Lịch tồn trống theo ngày trên Dashboard (`SchedulePage` — `RD-09`, kèm nút 1 chạm *Tạo đơn thuê từ lịch thử*).
- **Gate kiểm chứng:** Cấu hình `capacity = 2` khách/khung → mở Storefront chọn ngày mai thấy khung `10:00–10:30 (Còn 2 chỗ)` → đặt liên tiếp 2 lịch hẹn → nhìn lại trên Storefront thấy khung `10:00–10:30` chuyển sang `Đã kín chỗ` không cho bấm nữa; hủy 1 lịch trên Dashboard thấy khung giờ đó sáng trở lại `(Còn 1 chỗ)`.

---

### Phase 6 — Bán Hàng Cơ Bản (`Sales`), Chuông Thông Báo & Thống Kê Doanh Thu

- **Migration:** Tạo `V13__lean_sales_orders.sql`.
- **Công việc Backend (`sales`, `reporting`, `notification` gọn):**
  1. **Đặt Mua Online & Bán Tại Quầy POS (`SaleOrderService`):**
     - `POST /v1/storefront/shops/{slug}/sale-orders/checkout` (khách login) & `POST /v1/shops/{shopId}/sale-orders/pos` (nhân viên bán tại quầy): khóa `sale_stock` `FOR UPDATE`, kiểm tra `quantity_on_hand - quantity_reserved >= qty`, tăng `quantity_reserved` (giữ 30 phút cho đơn online chờ báo chuyển khoản; job giải phóng khi quá hạn).
     - `POST /v1/shops/{shopId}/sale-orders/{id}/confirm-payment`: nhân viên xác nhận đã nhận tiền → giảm `quantity_reserved`, giảm `quantity_on_hand`, ghi 1 dòng `inventory_movements(OUT)` và chuyển sang `PAID`.
     - `POST .../{id}/complete` (đánh dấu đã giao hàng hoàn tất) & `POST .../{id}/cancel` (hủy đơn, nếu đã trừ kho thì hoàn lại tồn kho kèm lý do).
  2. **Thông báo In-App & Thống kê Doanh thu (`reporting`):**
     - Ghi thông báo vào bảng `notifications` (`V9`) khi có *Đơn thuê mới / Báo chuyển khoản mới / Lịch hẹn thử đồ mới / Đơn mua mới* để hiển thị trên chuông TopBar của Dashboard (`GET /v1/shops/{shopId}/notifications`, `POST .../{id}/read`).
     - API Tổng quan Bàn làm việc & Báo cáo Tài chính (`GET /v1/shops/{shopId}/reports/summary?from=...&to=...`): tổng hợp **Doanh thu Cho thuê thực thu** (`advance + rental_paid + late_fee + damage_fee`), **Doanh thu Bán hàng thực thu**, **Tổng Tiền cọc đang giữ của khách** (`deposit_collected - deposit_refunded - applied_fees`), danh sách đơn cần giao/trả hôm nay và lịch thử đồ hôm nay.
- **Song hành Frontend:** `SaleCartDrawer`, `SaleCheckoutPage`, `SaleOrdersTab`, trang Tài chính gọn (`FinancePage`), `MarketingHomePage` và `PlatformAdmin` (`RD-09`, `RD-12`).
- **Gate kiểm chứng:** Mua 1 chiếc đầm online & bán 1 chiếc tại quầy → kiểm tra `sale_stock` trừ chính xác, chuông thông báo nổ tin mới và con số Doanh thu Thuê / Doanh thu Bán / Tiền cọc đang giữ trên Dashboard cộng khớp 100% với DB.

---

### Phase 7 — Gỡ Demo Fallback, Kiểm thử Tự động Trọng tâm & Deploy Pilot

- **Công việc Thực thi:**
  1. **Khóa sạch Production Mode trên FE:** Tắt hoàn toàn fallback `devtools/demo-store.ts` trên bản build thật; kiểm tra toàn bộ màn hình chạy mượt trên cả Desktop (`1440px`) và Mobile (`390px`).
  2. **Bộ Automated Tests Trọng tâm (PostgreSQL Testcontainers):** Tập trung viết đúng những bài test bảo vệ tiền và tồn kho quan trọng nhất:
     - **Test 1 (Chống đặt thuê lố không QR):** 10 luồng đồng thời đặt mẫu Size M chỉ còn 2 chiếc trống trong cùng ngày → đúng 2 đơn thành công, 8 đơn nhận `409 INSUFFICIENT_RENTAL_STOCK`.
     - **Test 2 (Chống đặt lịch thử đồ vượt sức chứa):** 4 luồng đồng thời đặt cùng khung giờ `capacity = 2` → đúng 2 lịch thành công, 2 lịch nhận `409 FITTING_SLOT_FULL`.
     - **Test 3 (Chống bán âm tồn kho):** 5 luồng đồng thời mua chiếc đầm cuối cùng → đúng 1 đơn giữ được hàng, không bao giờ âm `sale_stock`.
     - **Test 4 (Tất toán tiền cọc chính xác & Idempotency):** Bấm tất toán/hoàn cọc lặp 2 lần cùng `Idempotency-Key` không hoàn tiền 2 lần; tính đúng công thức `cọc - phí trễ - phí hỏng`.
     - **Test 5 (Cách ly Đa cửa hàng & Auth Replay):** Nhân viên Shop A không đọc/sửa được bất kỳ đơn/kho/lịch thử nào của Shop B (`403/404`); dùng lại refresh token cũ thu hồi ngay phiên đăng nhập.
     - Cập nhật `FlywayMigrationTest` verify sạch chuỗi `V1`–`V13` và giữ `ArchitectureTest` xanh.
  3. **Đóng gói Docker & Triển khai VPS Pilot:** Tạo `Dockerfile` cho BE/FE + `Nginx` HTTPS cùng origin + script backup PostgreSQL hằng đêm, đưa 1–2 shop dùng thử thực tế.

---

### Phase 8 — Production Hardening, Admin Bootstrap, SMTP Email & 100% Clean Production FE (`V14`)

- **Bối cảnh (2026-12-13):** Sau khi hoàn thành Phase 0–7 và rà soát toàn diện mã nguồn BE/FE/Infra, bổ sung Phase 8 để khóa chặt toàn bộ lỗi P0/P1/P2 trước khi chạy Pilot thật.
- **Kế hoạch thực thi chi tiết từng task (`H-01` → `H-10`):** Xem trọn bộ tại **[DipXinh_Phase8_Hardening_Email_Production_Plan.md](./DipXinh_Phase8_Hardening_Email_Production_Plan.md)**.
- **Trọng tâm chốt cứng:**
  1. **Platform Admin Env Bootstrap (Cách A):** Gắn `@Profile({"dev", "local"})` cho `DataInitializer`; tạo `PlatformAdminBootstrap` đọc `PLATFORM_ADMIN_BOOTSTRAP_EMAIL` & `PLATFORM_ADMIN_BOOTSTRAP_PASSWORD` từ `.env.prod` (chỉ tạo đúng 1 lần nếu chưa có, không hardcode mật khẩu).
  2. **Email SMTP & Xác minh Tài khoản (`V14` + `outbox_events`):** Tích hợp `spring-boot-starter-mail` qua `EmailOutboxWorker` chạy nền có retry; bắt buộc xác minh email khi đăng ký (kèm nút gửi lại), gửi mail đặt lại mật khẩu (`/reset-password`), mời nhân sự (`/invitations/accept`), và email xác nhận đơn thuê/mua/lịch thử/tất toán cọc cho khách hàng.
  3. **Vá P0 Backend:** Sửa self-invocation & self-deadlock `sales`, thêm job expire thuê 15p & khóa `FOR UPDATE` ở `reportTransfer`, sửa âm sổ cái tiền cọc khi `fees > deposit`, gắn `actor_user_id`/`target_order_id` vào `Idempotency-Key`, vá PII leak Fitting ẩn danh, tách quyền doanh thu `STAFF`, thêm `AuthenticationEntryPoint` (`401`), cắt `User-Agent <= 120`, mở `multipart` 5MB và `forward-headers-strategy: native`.
  4. **Frontend 100% Production sạch:** Xóa hoàn toàn `frontend/src/devtools/`, gỡ `demoStore`/`DEMO_ACCOUNTS`/`aurora-boutique` và cửa hậu `?role=PLATFORM_ADMIN`, nối `QuickLookupDialog` API thật, vá 4 lỗi `client.ts`, vòng lặp `ShopSelectorPage`, lệch contract (`202`, `recordedAt`, `role`, phí ship, múi giờ local) và bổ sung 3 trang `/verify-email`, `/reset-password`, `/invitations/accept`.
  5. **Chuẩn hóa kiến trúc & Hạ tầng:** Chuẩn hóa Hexagonal + ArchUnit layer rules trong `ArchitectureTest`, cứng hóa `Dockerfile` (`exec`), `nginx.conf` (`X-Forwarded-Proto` + security headers), `compose.prod.yaml` (cấu hình sẵn biến `SMTP_*`), và `backup-postgres.sh` (atomic + `gzip -t` + backup `uploads_pilot_data`).

---

## 4. Việc Cần Bắt Tay Làm Ngay Bây Giờ

Thực thi tuần tự **`H-01` → `H-10`** trong [DipXinh_Phase8_Hardening_Email_Production_Plan.md](./DipXinh_Phase8_Hardening_Email_Production_Plan.md) trước khi deploy VPS Pilot.

### Lệnh Chạy Nhanh trên Linux (Bash)

```bash
# 1. Bật PostgreSQL local (cổng 5433)
docker compose --env-file infra/docker/.env -f infra/docker/compose.yaml up -d

# 2. Chạy Backend (Phase 0–6 bỏ qua test khi build nhanh)
cd backend && ./mvnw -DskipTests spring-boot:run

# 3. Kiểm tra kiểu & chạy Frontend
cd frontend && npm run typecheck && npm run dev
```
