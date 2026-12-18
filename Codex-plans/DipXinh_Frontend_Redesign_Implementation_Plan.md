# DịpXinh — Kế Hoạch Triển Khai Redesign Frontend Tinh Gọn (`RD-01` → `RD-12`, Lean No-QR)

> **Mục đích tài liệu:** Bản kế hoạch thực thi chi tiết (Execution Playbook) cho toàn bộ quá trình Redesign và Tái cấu trúc Frontend của **DịpXinh** theo phạm vi **Lean MVP chốt ngày `06/12/2026`**:
> - **Bỏ hoàn toàn mã QR từng chiếc (`RentalUnit`)**, chuyển sang quản lý tồn kho thuê theo **Số lượng Biến thể (`rental_stock`: `quantity_total`, `quantity_maintenance`, `usable_qty`) × Khoảng ngày (+ đệm giặt 24h)**.
> - **Định giá trực tiếp trên biến thể** (`rental_base_price`, `rental_base_days`, `rental_extra_day_price`, `security_deposit_amount`, `sale_price`).
> - **Tất toán tiền cọc 1 bước ngay lúc nhận trả đồ** (`Hoàn cọc = max(0, Cọc − Phí trễ − Phí hỏng)`; hiện rõ tiền khách đóng bù nếu phí > cọc).
> - **Giữ Lịch hẹn thử đồ (`Fitting`) hiển thị trực quan các khung giờ trống theo sức chứa** để khách chọn giờ trên Storefront không cần đăng nhập.
> - **Giữ Bán hàng cơ bản (`Sales`)** (giỏ hàng tách theo `:slug` + bán tại quầy POS) và **3 Role cố định (`OWNER`, `MANAGER`, `STAFF`)**.
>
> **Cập nhật lần cuối:** 2026-12-13 | **Trạng thái hiện tại:** **Xong trọn `RD-01` → `RD-12`** trên nhánh `LongTH` · Tiếp theo: **`RD-13` (Phase 8 — Production Cutoff: Xóa sạch `devtools/`, vá Contract & Luồng Email/Reset/Invite)** theo [DipXinh_Phase8_Hardening_Email_Production_Plan.md](./DipXinh_Phase8_Hardening_Email_Production_Plan.md).
> **Tài liệu nguồn đối chiếu:** [DipXinh_Phased_BE_FE_Implementation_Plan.md](./DipXinh_Phased_BE_FE_Implementation_Plan.md) · [DESIGN_SYSTEM.md](../docs/frontend/DESIGN_SYSTEM.md) · [PROJECT_STATE.md](../.agents/memory/PROJECT_STATE.md)

---

## 1. Mục Tiêu, Kiến Trúc 5 Tầng & Chiến Lược Thực Thi

- **Goal:** Chuẩn hóa toàn bộ Frontend DịpXinh theo phong cách **"Modern Atelier Precision"** trên **kiến trúc 5 tầng (`app / domains / features / shared / devtools`)**, tối ưu thao tác tại quầy không cần quét QR (Dashboard) và trải nghiệm xem tồn trống / đặt thuê / chọn khung giờ thử đồ / đặt mua trên di động (Storefront).
- **Tech Stack hiện hữu (Zero Extra Dependencies — KHÔNG cài thêm package npm mới):** React 19, TypeScript (strict), Vite 8, Tailwind CSS v4 (`@tailwindcss/vite`), `react-router-dom` v7, `gsap` + `@gsap/react`, `lucide-react`.
- **Chiến lược thực thi (Phương án A — Song hành BE & FE):**
  1. **Giai đoạn 1 & 2 (`RD-01 → RD-06` — ĐÃ XONG & PUSH `LongTH_FE`):** Hoàn thiện Design System, UI/Patterns Kit, `shared/http`, cô lập `devtools/`, Lazy Router 4 cổng, `domains/auth + tenant`, cụm Auth và `ShopDashboardLayout` 6 nhóm.
  2. **Giai đoạn 3 → 6 Tinh gọn (`RD-07 → RD-12`):** Triển khai cuốn chiếu song hành với từng Phase Backend trong [DipXinh_Phased_BE_FE_Implementation_Plan.md](./DipXinh_Phased_BE_FE_Implementation_Plan.md) qua tầng `domains/*` (giữ fallback `devtools/demo-store.ts` cho endpoint BE chưa mở, tắt hoàn toàn ở Phase 7).

### Bản Đồ Ánh Xạ `domains/*` ↔ Backend Lean MVP (`V1–V13`)

| Module `frontend/src/domains/` | Backend Phase & Bảng chính | Hợp đồng API trọng tâm |
|---|---|---|
| `domains/auth/` | Phase 1 (`V2`: `app_users`, `auth_sessions`, `auth_refresh_tokens`) | `/v1/auth/{login,register,refresh,logout,logout-all,sessions,change-password,forgot-password}` |
| `domains/tenant/` | Phase 2 (`V3`, `V8`, `V10`: `shops`, `shop_memberships`, `shop_invitations`, `shop_settings`, `fitting_policies`) | `/v1/me/shops`, `/v1/shops`, `/v1/shops/{id}/{settings,members,invitations}`, `/v1/platform/shops` |
| `domains/catalog/` | Phase 3 (`V4`, `V11`: `categories`, `products`, `product_variants`, `rental_stock`, `sale_stock`, `inventory_movements`) | `/v1/shops/{id}/{categories,products,inventory,media/upload}`, `/v1/shops/{id}/variants/{vid}/{rental-stock,sale-stock}/adjust`, `/v1/storefront/shops/{slug}/products/{id}/rental-availability` |
| `domains/rental/` | Phase 4 & 5 (`V5`, `V6`, `V12`: `rental_orders`, `rental_order_items`, `fitting_appointments`, `fitting_items`) | `/v1/storefront/shops/{slug}/rental-orders`, `/v1/me/rental-orders/{id}/report-transfer`, `/v1/shops/{id}/rental-orders/{walk-in,confirm-advance,handover,return-and-settle,release-buffer-early,cancel}`, `/v1/storefront/shops/{slug}/fitting-slots`, `/v1/shops/{id}/fitting-appointments` |
| `domains/sales/` | Phase 6 (`V13`: `sale_carts`, `sale_orders`, `sale_order_items`) | `/v1/storefront/shops/{slug}/sale-orders/checkout`, `/v1/shops/{id}/sale-orders/{pos,confirm-payment,complete,cancel}` |
| `domains/reporting/` *(hoặc gộp `finance`)* | Phase 6 (`V7`, `V9`: `payment_transactions`, `notifications`) | `/v1/shops/{id}/reports/summary`, `/v1/shops/{id}/notifications` |

---

## 2. Ràng Buộc Toàn Cục (Global Constraints — Áp Dụng Mọi Task)

1. **Zero Extra Dependencies:** Không cài thêm bất kỳ thư viện npm nào (giữ nguyên `frontend/package.json`).
2. **Luật phụ thuộc 1 chiều (5 tầng):**
   - `app/*` → được import `features/*`, `domains/*`, `shared/*` (và `devtools/*` có điều kiện `import.meta.env.DEV`).
   - `features/*` → chỉ được import `domains/*` và `shared/*`. **Cấm import ngang** giữa `features/storefront`, `features/dashboard`, `features/platform`. **Cấm `features/*` import trực tiếp `devtools/demo-store.ts`** sau khi domain tương ứng đã dựng ở `domains/*`.
   - `domains/*` → TypeScript thuần (API, types, mappers, calculators), được import `shared/http`, `shared/utils` (và tạm fallback `devtools/demo-store` khi `VITE_ENABLE_DEMO_FALLBACK !== 'false'`).
   - `shared/*` → **0% nghiệp vụ DịpXinh**, không import `domains/*`, `features/*`, `devtools/*`.
3. **Quy chuẩn Style & Naming:**
   - **Cấm viết mã màu HEX thô trong JSX** (`bg-[#...]`, `text-[#...]`). Dùng 100% semantic token trong `src/styles/globals.css`.
   - **Typography:** 100% `font-sans` (`Be Vietnam Pro`) + `font-mono` (`JetBrains Mono`) cho Dashboard, Auth, Platform Admin. Chỉ dùng `font-display` (`Playfair Display`) cho tiêu đề lớn của Storefront & Marketing.
   - **Hậu tố file:** Route entry dùng `*Page.tsx` (xóa dần `*View.tsx`), ngăn kéo trượt cạnh dùng `*Drawer.tsx`, hộp thoại dùng `*Modal.tsx` / `*Dialog.tsx`. Giữ mỗi file `< 350 dòng`.
4. **Quy tắc Nghiệp vụ Lean No-QR MVP (`06/12/2026` — Khóa cứng):**
   - **Không xây bất kỳ màn hình sinh/in/quét/đổi mã QR nào.** Mọi khái niệm tồn thuê hiển thị theo Biến thể (`Size / Màu`) gồm `quantity_total`, `quantity_maintenance`, `usable_qty = quantity_total - quantity_maintenance`.
   - **3 Role cố định (`OWNER`, `MANAGER`, `STAFF`)** — không có ma trận bật/tắt từng permission lẻ, không có chuyển nhượng Owner 2 bước, không có đổi slug kèm bảng alias.
   - **Định giá trực tiếp trên biến thể** (`rental_base_price` cho `rental_base_days`, `rental_extra_day_price`, `security_deposit_amount`, `sale_price`) — bỏ policy JSONB, bỏ mùa cao điểm tự động, bỏ Combo động (`GarmentBundle`), bỏ CSV import.
   - **Đặt thuê & Giữ chỗ gọn:** Không có `PENDING_REVIEW`, không có `STAFF_REVIEW_HOLD`, không có nút gia hạn hold `+15p`, không có `Waitlist`. Khách đặt online (bắt buộc login) giữ chỗ `15 phút` (`AWAITING_TRANSFER`) để chuyển khoản 30% và bấm *"Tôi đã chuyển khoản"* → `AWAITING_VERIFICATION` → nhân viên xác nhận sang `CONFIRMED`.
   - **Giao đồ & Tất toán cọc 1 bước:** Giao (`CONFIRMED → IN_PROGRESS`) yêu cầu thu đủ `70%` tiền thuê còn lại + `100%` tiền cọc thế chân + tick checklist phụ kiện. Trả đồ (`IN_PROGRESS → COMPLETED`) tất toán 1 bước: `Hoàn cọc = max(0, Cọc − Phí trễ − Phí hỏng)` (nếu `Phí trễ + Phí hỏng > Cọc` thì hiện rõ `Khách cần đóng bù`), miễn phí trễ trong `60 phút` ân hạn, giữ đệm giặt `+24h` (có nút *Đã giặt xong — Mở kho sớm*). Bỏ `ReturnBatch` nhiều đợt, `DISPUTED` nhiều vòng, `Alteration` riêng và `DeliveryTask`.
   - **Lịch thử đồ (`Fitting`):** Khách chọn ngày → xem lưới **khung giờ trống theo `capacity`** → đặt không cần login (Tên + SĐT + Mẫu muốn thử + Ghi chú), **không khóa `rental_stock`**.
   - **Chính sách kiểm thử Phase 0–6:** Không viết automated test mới trước Phase 7; đóng mỗi task bằng `npm --prefix frontend run typecheck && npm --prefix frontend run build` + demo tay + **cập nhật `.agents/memory/PROJECT_STATE.md`** + commit/push lên `origin/LongTH_FE`.

---

## 3. Review Focus — 5 Điểm Dễ Lệch Giữa Code Cũ (`RD-01..06`) & Lean MVP Cần Chốt Chặn

1. **Dọn tàn dư QR & lệch đường dẫn Auth từ `RD-05`/`RD-06` (Xử lý ngay đầu `RD-07`):**
   - `src/domains/auth/auth.api.ts` đang gọi `/v1/me/sessions` & `/v1/me/sessions/revoke-others`, trong khi BE Phase 1 chuẩn là **`GET /v1/auth/sessions`**, **`DELETE /v1/auth/sessions/{id}`**, **`POST /v1/auth/logout-all`**, **`POST /v1/auth/change-password`** → phải đồng bộ ngay.
   - `DashboardSidebar.tsx`, `DashboardTopBar.tsx`, `QuickLookupDialog.tsx` và `domains/tenant/shop.api.ts` đang hiển thị nhãn **"Kho QR"**, nút icon QR mobile, ô tìm kiếm mã QR và hạn mức `QR: x/50` → chuyển toàn bộ sang **"Sản phẩm & Tồn kho"**, tìm kiếm theo **Mã đơn / Tên sản phẩm / SĐT khách**, và hạn mức **`Sản phẩm (productLimit)` + `Nhân viên (staffLimit)`**.
2. **Cách ly Tenant & 3 Role Cố định (`OWNER`, `MANAGER`, `STAFF`):** Đổi `:slug` xóa sạch state/màu shop cũ; `STAFF` bị ẩn hoàn toàn tổng doanh thu trên `TodayDeskPage`/`FinancePage`, tab Nhân sự và trang `ShopSettingsPage`.
3. **Tách biệt Giỏ Mua vs Đặt Thuê & Xóa lỗ hổng lộ đơn (`RD-10`, `RD-12`):** Xóa đoạn đọc `storeState.orders` của khách khác trên Header `StorefrontLayout`; giỏ mua tách theo `shopSlug` trong `saleCart.store.ts` (không giữ tồn kho tại giỏ).
4. **Biên tính tiền & Tất toán cọc 1 bước (`RD-07`, `RD-10`, `RD-11`):**
   - Phí trễ trong khung ân hạn `<= 60 phút` luôn gợi ý `0 ₫`.
   - Khi `lateFee + damageFee > depositCollected`: UI phải hiển thị rõ **`Khách cần đóng bù: X ₫`** (thay vì chỉ hiện `Hoàn cọc: 0 ₫`) và bắt buộc ghi `settlementNote` khi có phạt hoặc miễn phí.
   - Gửi kèm `Idempotency-Key` (UUID tạo sẵn theo hành động) cho các nút bấm tài chính quan trọng (`confirm-advance`, `handover`, `return-and-settle`, `checkout`) để tránh click đúp.
5. **Tranh chấp chỗ cuối Lịch thử đồ (`409 FITTING_SLOT_FULL`) & Tồn thuê (`409 INSUFFICIENT_RENTAL_STOCK`) (`RD-10`, `RD-11`):** Khi nhận `409`, UI không được xóa form khách đã nhập — tự động gọi lại API lấy slot/tồn mới nhất và báo rõ số chỗ/số chiếc còn lại.

---

## 4. Bản Đồ Tiến Độ Tinh Gọn (`RD-01` → `RD-12`)

| Task | Giai đoạn | Tên ngắn gọn | Song hành BE Phase | Trạng thái |
|---|---|---|---|---|
| **`RD-01`** | GĐ 1 — Nền tảng UI | Design Tokens, Typography, `shared/ui`, `shared/utils`, `<TenantThemeScope>` | Độc lập | **DONE** (`3cab911`) |
| **`RD-02`** | GĐ 1 — Nền tảng UI | Native `<dialog>`, `Drawer`, `PopoverMenu` top-layer, `AuditConfirmDialog` | Độc lập | **DONE** (`3cab911`) |
| **`RD-03`** | GĐ 1 — Nền tảng UI | `DataTable` `@container`, `Tabs`, `SegmentedControl`, `MoneyInput`, `Patterns` | Độc lập | **DONE** (`3cab911`) |
| **`RD-04`** | GĐ 2 — Khung 5 tầng | `shared/http`, cô lập `src/devtools/`, tách Lazy Router theo 4 cổng | Phase 0 / 1 BE | **DONE** (`3cab911`) |
| **`RD-05`** | GĐ 2 — Khung 5 tầng | `domains/auth` + `domains/tenant`, fix `ROLE_SHOP_MANAGER`, Redesign cụm Auth | Phase 1 / 2 BE | **DONE** (`4fc2b14`) |
| **`RD-06`** | GĐ 2 — Khung 5 tầng | Redesign `ShopDashboardLayout` (Sidebar 6 nhóm + Top Lookup Bar `⌘K`) | Phase 2 BE | **DONE** (`45bf395`) |
| **`RD-07`** | GĐ 3 — Vận hành Đơn | Đồng bộ Lean No-QR (`auth/sidebar`) + `domains/rental` + `TodayDeskPage`, `OrdersPage`, `RentalOrderDetailDrawer` (Tất toán 1 bước) & `WalkInPosDrawer` | Phase 1 & Phase 4 BE | **DONE** (`7221725`) |
| **`RD-08`** | GĐ 3 — Sản phẩm & Kho | `domains/catalog` + `InventoryPage` 3 tab (Sản phẩm & Giá trực tiếp · Tồn Thuê · Tồn Bán — không QR) | Phase 3 BE | **DONE** (`7221725`) |
| **`RD-09`** | GĐ 4 — Lịch, Thu chi & Cài đặt | `SchedulePage` (Lịch tồn trống theo Size + `FittingCalendarTab`), `FinancePage` gọn, `CustomersStaffPage` (3 Role) & `ShopSettingsPage` (`V10`) + xóa `shop-dashboard/` cũ | Phase 2 / 4 / 5 / 6 BE | **DONE** (`b737249`, `dc11cd8`) |
| **`RD-10`** | GĐ 5 — Storefront Catalog | `StorefrontHomePage`, `ProductListPage`, `ProductDetailPage` (chọn Size + Ngày xem số lượng trống & giá) + sửa lộ đơn Header | Phase 3 BE | **DONE** (`b737249`) |
| **`RD-11`** | GĐ 5 — Đặt Thuê & Thử Đồ | `RentCheckoutPage` (Hold 15p + báo CK), **`FittingBookingPage` (chọn khung giờ trống)** & `CustomerOrdersPage` | Phase 4 / 5 BE | **DONE** (`b737249`) |
| **`RD-12`** | GĐ 6 — Bán Hàng & Admin | `domains/sales` (`SaleCartDrawer`, `SaleCheckoutPage`, `SaleOrdersTab`), Chuông thông báo `notifications`, `MarketingHomePage` & `PlatformAdmin` gọn + dọn shim | Phase 2 / 6 BE | **DONE** (`dc11cd8`) |
| **`RD-13`** | GĐ 7 — Production Cutoff (Phase 8) | **Xóa sạch `frontend/src/devtools/`**, gỡ `demoStore`/`DEMO_ACCOUNTS`/`aurora-boutique`/`shared/model/domain.ts`, vá `client.ts` & contract FE–BE, thêm `/verify-email` · `/reset-password` · `/invitations/accept`, vá RBAC/múi giờ/phí ship | Phase 8 (`H-05` → `H-07`) | **NEXT** |

> **Gợi ý thứ tự chạy khi làm song hành từng Phase Backend (Phương án A):**
> - **Khi đang mở BE Phase 1–2:** Làm phần đồng bộ Auth/Sidebar trong `RD-07` + Nhân sự/Cài đặt (`RD-09`).
> - **Khi mở BE Phase 3 (`V11`):** Làm **`RD-08`** (Dashboard Kho 3 tab) + **`RD-10`** (Storefront Catalog & PDP).
> - **Khi mở BE Phase 4 (`V12`):** Làm **`RD-07`** (Dashboard Đơn thuê & Tất toán 1 bước) + phần Đặt thuê của **`RD-11`**.
> - **Khi mở BE Phase 5 (`Fitting`):** Làm **`FittingBookingPage`** (`RD-11`) + **`SchedulePage`** (`RD-09`).
> - **Khi mở BE Phase 6 (`V13` Sales + Reports + Notifications):** Làm **`RD-12`** + **`FinancePage`** (`RD-09`).
> - **Nếu muốn dựng FE trước trên demo fallback rồi nối BE sau:** Cứ chạy thẳng tuần tự **`RD-07 → RD-08 → RD-09 → RD-10 → RD-11 → RD-12`**!

---

## 5. Chi Tiết Thực Thi Từng Task (Đọc Là Làm Ngay)

---

### `RD-01` → `RD-06` — Nền Tảng Design System, Kiến Trúc 5 Tầng, Auth & App Shell `[DONE — 2026-12-06]`

- **`RD-01` (`3cab911`):** `globals.css` + `index.html` (`Be Vietnam Pro`, `Playfair Display`, `JetBrains Mono`), `src/shared/utils/*`, `src/shared/ui/*`, `<TenantThemeScope>` cô lập không sửa `:root`, sửa token lỗi & xóa `font-serif` trên Dashboard.
- **`RD-02` (`3cab911`):** Native `<dialog>` (`Dialog.tsx`, `ConfirmDialog.tsx`, `Drawer.tsx`), `PopoverMenu.tsx` (`popover="auto"` top-layer, thay `DropdownMenu`), `src/shared/patterns/AuditConfirmDialog.tsx`.
- **`RD-03` (`3cab911`):** `DataTable.tsx` (`@container (width>=640px)` sticky header + Card-Row mobile), `Tabs.tsx`, `SegmentedControl.tsx`, `MoneyInput.tsx`, `Checkbox.tsx`, `Switch.tsx`, `PageHeader.tsx`, `FilterToolbar.tsx`, `MoneySummaryList.tsx`.
- **`RD-04` (`3cab911`):** `src/shared/http/*` (giữ nguyên uncommitted `shared/api/client.ts` & `types.ts`), cô lập `src/devtools/` (`demo-store.ts`, `UIShowcasePage.tsx`, `DevSimulatorToolbar.tsx`), tách Lazy Router 4 cổng (`storefront/dashboard/platform.routes.tsx`, giảm main bundle xuống `< 300 kB`).
- **`RD-05` (`4fc2b14`):** `src/domains/auth/*`, `src/domains/tenant/*`, mở `ROLE_SHOP_MANAGER` trên `RoleGuard`, seed mẫu cho `aurora-boutique`, redesign `LoginPage`, `RegisterPage`, `ForgotPasswordPage`, `ShopSelectorPage`, `CreateShopDialog` (native `<Dialog>`), thêm `AccountSessionsPage` (`/account/security`).
- **`RD-06` (`45bf395`):** `ShopDashboardLayout.tsx` + `DashboardSidebar.tsx` (6 nhóm + nút thu gọn `localStorage`), `DashboardTopBar.tsx`, `QuickLookupDialog.tsx` (`⌘K`), mobile `<Drawer side="left">`, chuẩn hóa `dashboard.routes.tsx`.

---

### `RD-07` — Đồng Bộ Lean No-QR + `domains/rental` + `TodayDeskPage`, `OrdersPage`, `RentalOrderDetailDrawer` (Tất Toán 1 Bước) & `WalkInPosDrawer`

- **Phụ thuộc:** `RD-02`, `RD-03`, `RD-06` | **Song hành BE:** Phase 1 & Phase 4 BE (`V12`)
- **Mục tiêu:**
  1. Dọn sạch tàn dư QR & lệch đường dẫn Auth từ `RD-05`/`RD-06` cho khớp 100% Lean No-QR MVP.
  2. Dựng tầng `src/domains/rental/` cho vòng đời đơn thuê số lượng không QR (`PENDING_PAYMENT → CONFIRMED → IN_PROGRESS → COMPLETED | CANCELLED | EXPIRED`).
  3. Thay `ShopDashboardHomeView` và Placeholder `/orders` bằng `TodayDeskPage`, `OrdersPage`, `RentalOrderDetailDrawer` (xử lý trọn **Xác nhận cọc 30% → Giao đồ thu 70%+cọc → Trả đồ & Tất toán 1 bước**) và `WalkInPosDrawer` (tạo đơn tại quầy/Zalo chỉ cần Tên + SĐT).

**Files:**
- Sửa (Đồng bộ Lean No-QR từ `RD-05`/`RD-06`):
  - `frontend/src/domains/auth/auth.api.ts` — sửa endpoint sang đúng BE Phase 1: `GET /v1/auth/sessions`, `DELETE /v1/auth/sessions/{id}`, `POST /v1/auth/logout-all`, và thêm `changePassword({ currentPassword, newPassword })` (`POST /v1/auth/change-password`).
  - `frontend/src/features/auth/pages/AccountSessionsPage.tsx` — bổ sung khối Đổi mật khẩu cơ bản gọi `authApi.changePassword()`.
  - `frontend/src/domains/tenant/tenant.types.ts` & `shop.api.ts` — đổi `SubscriptionQuotaSummary` từ `qrUsed/qrLimit` sang **`productUsed/productLimit` + `staffUsed/staffLimit`** (`status: 'TRIALING' | 'ACTIVE' | 'SUSPENDED'`); tinh gọn `ShopSettingsDto` khớp đúng `V10` (`businessHours`, `bankAccountInfo`, `postReturnBufferHours`, `lateReturnGraceMinutes`, `shippingFee`, `freeShippingThreshold`, `fittingSlotMinutes`, `fittingCapacity`).
  - `frontend/src/app/layouts/components/DashboardSidebar.tsx` — đổi nhãn mục 4 thành **`Sản phẩm & Tồn kho`**, mục 5 thành **`Tài chính & Cọc`** (Staff: `Thu tiền`), thẻ Quota hiển thị **`SP: x/y` & `NV: a/b`**.
  - `frontend/src/app/layouts/components/DashboardTopBar.tsx` & `QuickLookupDialog.tsx` — bỏ icon QR mobile, đổi placeholder thành **`Tìm mã đơn, tên sản phẩm, SĐT...`**, đổi `QuickLookupDialog` sang tìm theo **Đơn thuê**, **Sản phẩm / Biến thể**, **Khách hàng** (bỏ nhóm `Mã QR Thực Thể`).
  - `frontend/src/app/router/dashboard.routes.tsx` — nối route `index` sang `TodayDeskPage` và route `orders` sang `OrdersPage`.
- Tạo mới trong `frontend/src/domains/rental/`:
  - `rental.types.ts` — `RentalOrderStatus` (`'PENDING_PAYMENT' | 'CONFIRMED' | 'IN_PROGRESS' | 'COMPLETED' | 'CANCELLED' | 'EXPIRED'`), `RentalHoldStage` (`'AWAITING_TRANSFER' | 'AWAITING_VERIFICATION' | 'CONFIRMED' | 'RELEASED'`), `OrderChannel` (`'STOREFRONT' | 'IN_STORE_POS'`), `AccessoryCheckItem` (`{ name: string; qty: number; handedOver?: boolean; returnedOk?: boolean }`), `RentalOrderItemDto` (`variantId`, `productTitle`, `sizeLabel`, `colorLabel`, `quantity`, `rentalBasePrice`, `rentalExtraDayPrice`, `depositPerUnit`, `lineRentalTotal`, `lineDepositTotal`), `RentalOrderDto` (khớp đủ cột `V12`: `publicCode`, `status`, `holdStage`, `holdExpiresAt`, `transferProofRef`, `pickupAt`, `returnDueAt`, `blockEndAt`, `deliveryMethod`, `deliveryAddress`, `deliveryFee`, `alterationNote`, `accessoriesChecklist`, `rentalAmount`, `advanceRequired`, `advancePaid`, `rentalPaid`, `depositRequired`, `depositCollected`, `lateFee`, `damageFee`, `depositRefunded`, `settlementNote`, `handedOverAt`, `returnedAt`, `settledAt`), `WalkInOrderPayload`, `ReturnAndSettlePayload`, `FittingSlotDto`, `FittingAppointmentDto`.
  - `rental.mappers.ts` — `RENTAL_STATUS_META` (nhãn tiếng Việt + `BadgeTone`), `HOLD_STAGE_META`, hàm thuần `calculateRentalPrice(variant, days, qty)`, hàm thuần `calculateOneStepSettlement({ depositCollected, lateFee, damageFee })` → `{ depositRefunded, customerMustPayExtra }`, hàm thuần `suggestLateFee({ returnDueAt, returnedAt, graceMinutes, extraDayPrice })`.
  - `booking.api.ts` — nối BE Phase 4 với fallback `devtools/demo-store`:
    - `listOrders(shopId, filter?)` → `GET /v1/shops/{shopId}/rental-orders`
    - `getOrderDetail(shopId, orderId)` → `GET /v1/shops/{shopId}/rental-orders/{orderId}`
    - `createWalkInOrder(shopId, payload, idempotencyKey)` → `POST /v1/shops/{shopId}/rental-orders/walk-in`
    - `confirmAdvance(shopId, orderId, payload, idempotencyKey)` → `POST /v1/shops/{shopId}/rental-orders/{orderId}/confirm-advance`
    - `handoverOrder(shopId, orderId, payload, idempotencyKey)` → `POST /v1/shops/{shopId}/rental-orders/{orderId}/handover`
    - `returnAndSettleOrder(shopId, orderId, payload, idempotencyKey)` → `POST /v1/shops/{shopId}/rental-orders/{orderId}/return-and-settle`
    - `releaseBufferEarly(shopId, orderId)` → `POST /v1/shops/{shopId}/rental-orders/{orderId}/release-buffer-early`
    - `cancelOrder(shopId, orderId, payload)` → `POST /v1/shops/{shopId}/rental-orders/{orderId}/cancel`
  - `fitting.api.ts` — chuẩn bị sẵn cho Phase 5 (`RD-09` & `RD-11`):
    - `getStorefrontSlots(slug, date)` → `GET /v1/storefront/shops/{slug}/fitting-slots?date=YYYY-MM-DD`
    - `bookStorefrontFitting(slug, payload)` → `POST /v1/storefront/shops/{slug}/fitting-appointments`
    - `listShopFittings(shopId, date?)` → `GET /v1/shops/{shopId}/fitting-appointments`
    - `updateFittingStatus(shopId, id, status)` → `PATCH /v1/shops/{shopId}/fitting-appointments/{id}/status`
  - `index.ts`.
- Tạo mới trong `frontend/src/features/dashboard/overview/`:
  - `TodayDeskPage.tsx` — 4 Action KPI Cards (bấm vào lọc thẳng `/orders?status=...`; thẻ 4 hiện *Tổng tiền cọc đang giữ* với Owner/Manager và *Đơn chờ trả hôm nay* với Staff) + bố cục 2 cột `8/4`: trái là bảng điều phối 3 tab (`Chờ xác nhận cọc` · `Giao hôm nay` · `Nhận trả hôm nay`), phải là danh sách **Lịch hẹn thử đồ hôm nay** (nút 1 chạm *Tạo đơn thuê*).
- Tạo mới trong `frontend/src/features/dashboard/orders/`:
  - `OrdersPage.tsx` — `PageHeader` + `SegmentedControl` 2 chế độ (`Đơn Cho Thuê` | `Đơn Bán Hàng` — tab Bán hàng giữ placeholder ngắn chờ `RD-12`) + `FilterToolbar` theo vòng đời (`Tất cả`, `Chờ CK / Đối soát`, `Đã xác nhận`, `Đang thuê`, `Hoàn tất`, `Đã hủy`) + `DataTable` `@container` (bấm dòng mở `RentalOrderDetailDrawer`). Hỗ trợ đọc query params `?orderId=...`, `?status=...`, `?action=walkin`.
  - `RentalOrderDetailDrawer.tsx` — `<Drawer size="lg" mobileSheet>` xử lý trọn vòng đời 1 đơn trên 1 màn hình:
    - Tóm tắt khách hàng, ngày nhận → trả, địa chỉ/phí giao, `alterationNote`, danh sách mẫu & số lượng theo Size/Màu.
    - **Khối tác nghiệp theo đúng trạng thái + Thanh CTA cố định đáy:**
      - `PENDING_PAYMENT`: hiển thị `holdStage` (`AWAITING_TRANSFER` đếm ngược `15p` hoặc `AWAITING_VERIFICATION` kèm `transferProofRef`), nút **`Xác nhận đã nhận cọc 30% (CONFIRMED)`** + nút phụ **`Hủy đơn`** (`AuditConfirmDialog`).
      - `CONFIRMED`: khối thu nốt **`70%` tiền thuê còn lại + `100%` tiền cọc thế chân** (chọn tiền mặt / chuyển khoản) + **`Checkbox` tick đủ `accessoriesChecklist`** → nút **`Xác nhận thu tiền & Giao đồ (IN_PROGRESS)`** + nút phụ **`Hủy đơn / Khách không đến`**.
      - `IN_PROGRESS`: khối **Nhận trả & Tất toán tiền cọc 1 bước**:
        - Tick kiểm `accessoriesChecklist` khi trả (bỏ tick hiện cảnh báo thiếu phụ kiện).
        - Ô `MoneyInput` **`Phí trả trễ`** (tự gợi ý `0 ₫` nếu trễ `<= 60 phút`, vượt ngưỡng tự gợi ý số ngày trễ × `rentalExtraDayPrice`, nhân viên có thể sửa/miễn) + ô `MoneyInput` **`Phí đền bù hư hỏng / mất phụ kiện`** + ô `Textarea` ghi chú tất toán.
        - `MoneySummaryList` tự tính tức thời: *Cọc đã giữ* − *Phí trễ* − *Phí hỏng* → **`Tiền hoàn lại khách`** (xanh lá) **HOẶC** **`Khách cần đóng bù`** (đỏ, nếu phí > cọc).
        - Nút chính **`Xác nhận hoàn cọc & Đóng đơn (COMPLETED)`**.
      - `COMPLETED`: hiển thị biên lai tất toán đã chốt; nếu `blockEndAt > now` hiện thêm nút phụ **`Đã giặt xong — Mở kho sớm`** (`releaseBufferEarly`).
  - `WalkInPosDrawer.tsx` — `<Drawer size="lg">` tạo đơn thuê tại quầy / Zalo: nhập Tên + SĐT (tự gợi ý khách cũ từ `customer_profiles`), chọn Ngày nhận/trả, chọn Sản phẩm + Size/Màu + Số lượng (hiển thị số lượng còn trống trong khoảng ngày), ghi chú số đo/sửa đồ (`alterationNote`), chọn Nhận tại tiệm / Giao tận nơi (+ `MoneyInput` phí ship), checkbox *Đã thu cọc 30% tại quầy → Xác nhận `CONFIRMED` ngay*.

**Checklist từng bước:**
- [ ] **Bước 1:** Đồng bộ `src/domains/auth/auth.api.ts` (`/v1/auth/sessions`, `/v1/auth/logout-all`, `/v1/auth/change-password`) và thêm form Đổi mật khẩu vào `AccountSessionsPage.tsx`.
- [ ] **Bước 2:** Cập nhật `domains/tenant/{tenant.types,shop.api}.ts`, `DashboardSidebar.tsx`, `DashboardTopBar.tsx`, `QuickLookupDialog.tsx` sang Lean No-QR (`SP/NV` quota, bỏ tìm QR, đổi nhãn `Sản phẩm & Tồn kho`).
- [ ] **Bước 3:** Dựng hoàn chỉnh `src/domains/rental/{rental.types,rental.mappers,booking.api,fitting.api,index}.ts` kèm hàm tính giá trực tiếp, ân hạn `60p` và tất toán 1 bước.
- [ ] **Bước 4:** Xây `TodayDeskPage.tsx` (100% dữ liệu từ `domains/rental`, ẩn tổng cọc/doanh thu nhạy cảm theo role).
- [ ] **Bước 5:** Xây `OrdersPage.tsx`, `RentalOrderDetailDrawer.tsx` (đủ 4 trạng thái tác nghiệp + `Idempotency-Key` + nút *Mở kho sớm*) và `WalkInPosDrawer.tsx`.
- [ ] **Bước 6:** Gắn `TodayDeskPage` và `OrdersPage` vào `dashboard.routes.tsx`.

**Cổng kiểm chứng (`Gate RD-07`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi; `rg -n "Kho QR|Mã QR" frontend/src/app/layouts` → 0 kết quả.
- Demo tay:
  1. Mở `/dashboard/aurora-boutique` → thấy 4 KPI thực + bảng đơn trong ngày + lịch thử hôm nay; bấm `+ Đơn Walk-in` tạo 1 đơn mới bằng Tên + SĐT.
  2. Mở `/dashboard/aurora-boutique/orders` → bấm vào 1 đơn → chạy trọn 1 vòng trên `RentalOrderDetailDrawer`: `Xác nhận cọc 30%` → tick phụ kiện & `Giao đồ` → nhập `Phí hỏng 50.000 ₫` thấy tự tính `Hoàn cọc = Cọc − 50.000 ₫` → bấm `Xác nhận hoàn cọc & Đóng đơn` → thấy nút `Đã giặt xong — Mở kho sớm`.
  3. Thử nhập `Phí hỏng > Cọc` → xác nhận UI hiện rõ `Khách cần đóng bù`.

---

### `RD-08` — `domains/catalog` & `InventoryPage` 3 Tab Gọn (Sản Phẩm & Giá Trực Tiếp · Tồn Thuê · Tồn Bán)

- **Phụ thuộc:** `RD-03`, `RD-06` | **Song hành BE:** Phase 3 BE (`V11`)
- **Mục tiêu:** Thay `ShopInventoryView` cũ (đang dùng `RentalUnit` & QR) bằng `InventoryPage.tsx` 3 tab gọn nhẹ đúng mô hình Lean No-QR: định giá trực tiếp trên từng biến thể, quản lý tồn kho cho thuê theo số lượng (`rental_stock`) và tồn kho bán độc lập (`sale_stock`).

**Files:**
- Tạo mới trong `frontend/src/domains/catalog/`:
  - `catalog.types.ts` — `CategoryDto`, `AccessoryTemplate` (`{ name: string; qty: number }`), `ProductVariantDto` (`id`, `variantSku`, `sizeLabel`, `colorLabel`, `garmentMeasurementsCm`, `rentalBasePrice`, `rentalBaseDays`, `rentalExtraDayPrice`, `securityDepositAmount`, `salePrice`, `compareAtSalePrice`, `rentalStock: { quantityTotal: number; quantityMaintenance: number; usableQty: number }`, `saleStock: { quantityOnHand: number; quantityReserved: number; availableQty: number }`), `ProductDto` (`id`, `sku`, `title`, `categoryId`, `description`, `images`, `supportsRental`, `supportsSale`, `isPublished`, `includedAccessories`, `variants`), `InventoryMovementDto`, `VariantRentalAvailabilityDto` (`variantId`, `sizeLabel`, `colorLabel`, `availableQty`, `usableQty`, `rentalDays`, `rentalTotal`, `advanceRequired`, `securityDepositAmount`).
  - `catalog.api.ts` — `listCategories`, `createCategory`, `deleteCategory`, `listProducts`, `getProduct`, `createProduct`, `updateProduct`, `togglePublish`, `uploadMedia` (`POST /v1/shops/{shopId}/media/upload`), `getStorefrontProducts`, `getStorefrontProductDetail`, `getStorefrontRentalAvailability` (`GET /v1/storefront/shops/{slug}/products/{id}/rental-availability?pickupAt=...&returnDueAt=...`).
  - `inventory.api.ts` — `getInventorySnapshot` (`GET /v1/shops/{shopId}/inventory`), `adjustRentalStock` (`POST /v1/shops/{shopId}/variants/{variantId}/rental-stock/adjust` — nhận `{ totalDelta, maintenanceDelta, reason }`), `adjustSaleStock` (`POST /v1/shops/{shopId}/variants/{variantId}/sale-stock/adjust` — nhận `{ quantityDelta, reason, idempotencyKey }`), `listMovements`.
  - `index.ts`.
- Tạo mới trong `frontend/src/features/dashboard/inventory/`:
  - `InventoryPage.tsx` — `PageHeader` + `Tabs` 3 mục ngang:
    1. **`Sản phẩm & Bảng giá` (`CatalogTab.tsx`):** `FilterToolbar` (tìm theo tên/SKU, lọc *Cho thuê* / *Bán* / *Đang hiển thị* / *Bản nháp*) + `DataTable` hiển thị ảnh `3:4`, tên, danh mục, cờ Thuê/Bán, giá thuê cơ bản, giá bán, tổng `usableQty` / `availableQty`, `Switch` bật/tắt `Publish`, và `PopoverMenu` sửa/ẩn.
    2. **`Tồn kho Cho thuê` (`RentalStockTab.tsx`):** bảng theo từng Biến thể (`Sản phẩm · Size / Màu`), cột `Tổng số chiếc (quantity_total)` · `Bảo trì / Hỏng (quantity_maintenance)` · `Khả dụng cho thuê (usable_qty)` + nút **`Điều chỉnh tồn`** mở `AdjustRentalStockModal` (nhập thêm đồ mới, giảm thanh lý, hoặc đánh dấu số chiếc đang sửa/hỏng — bắt buộc lý do).
    3. **`Tồn kho Bán` (`SaleStockTab.tsx`):** bảng theo từng Biến thể có `supportsSale`, cột `Tồn thực tế (on_hand)` · `Đang giữ đơn (reserved)` · `Còn bán được (available)` + nút **`Nhập / Kiểm kê kho`** (`AdjustSaleStockModal` gửi `Idempotency-Key` + lý do) + bảng nhỏ lịch sử biến động `inventory_movements`.
  - `ProductFormDrawer.tsx` — `<Drawer size="xl">` thêm/sửa sản phẩm với 4 khối rõ ràng:
    1. Thông tin cơ bản, danh mục, cờ `Hỗ trợ Cho thuê` / `Hỗ trợ Bán` (bắt buộc chọn ít nhất 1), `Switch` Publish.
    2. Thư viện ảnh sản phẩm (upload qua `catalogApi.uploadMedia` + xem trước/xóa/chọn ảnh đại diện).
    3. **Checklist phụ kiện đi kèm (`AccessoryChecklistEditor.tsx`):** thêm/xóa nhanh cặp `{ Tên phụ kiện, Số lượng }` (VD: `Quần lụa trắng × 1`, `Mấn đội đầu × 1`).
    4. **Bảng Biến thể Size/Màu & Định giá trực tiếp:** từng dòng biến thể có `Size`, `Màu`, thông số cm (Ngực/Eo/Dài), `MoneyInput` cho `Giá thuê cơ bản` + số ngày cơ bản (mặc định `1 ngày`), `Giá ngày thêm`, `Tiền cọc`, `Giá bán` (và `Giá gốc gạch ngang` tùy chọn), cùng số lượng tồn thuê/bán khởi tạo.
- Sửa:
  - `frontend/src/app/router/dashboard.routes.tsx` — nối route `inventory` sang `InventoryPage`.

**Checklist từng bước:**
- [ ] **Bước 1:** Dựng `src/domains/catalog/{catalog.types,catalog.api,inventory.api,index}.ts` khớp 100% `V11` và API Phase 3 BE (có fallback `devtools/demo-store`).
- [ ] **Bước 2:** Xây `AccessoryChecklistEditor.tsx` và `ProductFormDrawer.tsx` (dùng `MoneyInput`, `Switch`, `Checkbox`, validate `supportsRental || supportsSale`).
- [ ] **Bước 3:** Xây `CatalogTab.tsx`, `RentalStockTab.tsx` (+ `AdjustRentalStockModal`), `SaleStockTab.tsx` (+ `AdjustSaleStockModal`) và gộp vào `InventoryPage.tsx`.
- [ ] **Bước 4:** Nối `InventoryPage` vào `dashboard.routes.tsx`.

**Cổng kiểm chứng (`Gate RD-08`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay:
  1. Mở `/dashboard/aurora-boutique/inventory` → tạo sản phẩm mới gồm 2 size S/M, nhập trực tiếp giá thuê `300.000 ₫/ngày`, thêm ngày `100.000 ₫`, cọc `500.000 ₫`, 2 phụ kiện đi kèm → lưu xuất hiện ngay trên bảng.
  2. Chuyển sang tab `Tồn kho Cho thuê` → bấm Điều chỉnh thêm `+2` chiếc và đánh dấu `1` chiếc đang bảo trì → kiểm tra `Khả dụng = Tổng − Bảo trì`.
  3. Chuyển sang tab `Tồn kho Bán` → nhập `+5` chiếc kèm lý do → thấy dòng mới xuất hiện trong lịch sử biến động.

---

### `RD-09` — `SchedulePage` (Lịch Tồn Trống & Lịch Thử Đồ), `FinancePage` Gọn, `CustomersStaffPage` (3 Role) & `ShopSettingsPage` (`V10`) + Xóa Code Cũ

- **Phụ thuộc:** `RD-07`, `RD-08` | **Song hành BE:** Phase 2, 4, 5, 6 BE (`V10`, `V6`, Reports)
- **Mục tiêu:** Hoàn thiện 4 phân hệ còn lại của Shop Dashboard khớp 100% Lean MVP (`Schedule`, `Finance`, `Customers & Staff`, `Settings`) và **xóa dứt điểm thư mục `src/features/shop-dashboard/` cũ** (gồm file mồ côi `ShopDashboardPage.tsx` 2.982 dòng).

**Files:**
- Tạo mới trong `frontend/src/domains/reporting/`:
  - `reporting.types.ts` & `reporting.api.ts` & `index.ts` — `getFinancialSummary(shopId, { from, to })` (`GET /v1/shops/{shopId}/reports/summary`), `listTransactions(shopId, filter)`, `listNotifications(shopId)` (`GET /v1/shops/{shopId}/notifications`), `markNotificationRead(shopId, id)`.
- Tạo mới trong `frontend/src/features/dashboard/schedule/`:
  - `SchedulePage.tsx` — `Tabs` 2 mục (`Lịch Tồn Thuê Theo Ngày` | `Lịch Hẹn Thử Đồ`, đọc query `?tab=fittings`):
    1. **`RentalStockCalendarTab.tsx`:** lưới 7 hoặc 14 ngày tới (có nút lùi/tiến tuần + lọc sản phẩm); mỗi dòng là `Sản phẩm — Size / Màu`, mỗi ô ngày hiển thị **`còn trống / tổng khả dụng`** với 3 màu trực quan (xanh còn nhiều `> 1`, vàng còn `1`, xám `0 / hết`). Bấm vào ô có đơn mở popover liệt kê nhanh các đơn chiếm lịch ngày đó.
    2. **`FittingCalendarTab.tsx`:** chọn ngày + hiển thị từng khung giờ mở cửa theo `fitting_policies` (ví dụ `09:00–09:30 · 2/2 chỗ`, `09:30–10:00 · 1/2 chỗ`), ghi rõ *"Lịch thử không giữ tồn kho thuê"*. Mỗi lịch hẹn có nút chuyển trạng thái (`Đã đến — COMPLETED` · `Không đến — NO_SHOW` · `Hủy — CANCELLED`, khi hủy/`NO_SHOW` tự mở lại chỗ trống ngay) và nút 1 chạm **`Tạo đơn thuê tại quầy`** mở `WalkInPosDrawer` điền sẵn Tên + SĐT + Mẫu khách vừa thử!
- Tạo mới trong `frontend/src/features/dashboard/finance/`:
  - `FinancePage.tsx` — tách bạch **Doanh thu** vs **Tiền cọc đang giữ**:
    - 3 thẻ KPI tổng hợp (ẩn thẻ Doanh thu Thuê & Doanh thu Bán với `SHOP_STAFF`, chỉ hiện cho `OWNER` / `MANAGER`):
      1. *Doanh thu Cho thuê thực thu* (`advance + rental_paid + late_fee + damage_fee`)
      2. *Doanh thu Bán hàng thực thu*
      3. *Tổng Tiền cọc đang giữ của khách* (`deposit_collected - deposit_refunded - applied_fees`)
    - Bộ lọc khoảng ngày (`Hôm nay`, `7 ngày`, `Tháng này`, `Tùy chọn`) + `DataTable` lịch sử giao dịch thu tiền / thu cọc / hoàn cọc (mã đơn, loại dòng tiền, phương thức, số tiền `font-mono tabular-nums`, thời gian).
- Tạo mới trong `frontend/src/features/dashboard/customers-staff/`:
  - `CustomersStaffPage.tsx` — 2 tab (`Khách hàng` | `Nhân sự & Lời mời` — ẩn tab Nhân sự với `SHOP_STAFF`, đọc query `?tab=staff`):
    - `CustomersTab.tsx` + `CustomerDetailDrawer.tsx`: danh sách `customer_profiles`, tìm theo Tên/SĐT, Drawer xem số đo (cm) và lịch sử đơn thuê + đơn mua của khách.
    - `StaffTab.tsx` + `InviteStaffModal.tsx`: danh sách nhân viên active (`OWNER` / `MANAGER` / `STAFF`), danh sách lời mời `shop_invitations` đang `PENDING` (kèm nút Hủy lời mời), nút **`Mời nhân viên`** chọn vai trò cố định `MANAGER` hoặc `STAFF` (chỉ Owner mời được Manager; kiểm hạn mức `staffUsed / staffLimit`), nút vô hiệu hóa nhân viên nghỉ việc (`AuditConfirmDialog`). **Không có ma trận bật/tắt permission lẻ.**
- Tạo mới trong `frontend/src/features/dashboard/settings/`:
  - `ShopSettingsPage.tsx` — 3 tab gọn khớp `V10` (chỉ `OWNER` và `MANAGER` truy cập):
    1. `Thông tin & Nhận diện`: Tên shop, mô tả, hotline, địa chỉ, chọn màu nhấn shop (xem trước ngay qua `<TenantThemeScope>`), giờ mở cửa (`business_hours.open` / `close`), thông tin tài khoản ngân hàng nhận chuyển khoản (`bank_account_info`).
    2. `Vận hành Thuê & Thử đồ`: giờ đệm giặt ủi (`post_return_buffer_hours`, mặc định `24h`), ân hạn trả trễ (`late_return_grace_minutes`, mặc định `60p`), thời lượng ca thử (`slot_minutes`: `30` hoặc `60` phút) và sức chứa phòng thử (`capacity`, mặc định `2` khách/ca).
    3. `Giao hàng & Gói cước`: phí giao hàng nội thành (`shipping_fee`), ngưỡng miễn phí ship (`free_shipping_threshold`), và thẻ thông tin gói hiện tại (`staffLimit`, `productLimit`).
- Sửa & Xóa:
  - Sửa `frontend/src/app/router/dashboard.routes.tsx` — nối `schedule`, `finance`, `customers-staff`, `settings` sang 4 trang mới, **xóa toàn bộ `DashboardSubpagePlaceholder`** khỏi Dashboard.
  - Chuyển `ShopSelectorPage.tsx` sang `frontend/src/features/dashboard/customers-staff/ShopSelectorPage.tsx` (hoặc `src/features/auth/pages/ShopSelectorPage.tsx`) và **XÓA SẠCH thư mục `frontend/src/features/shop-dashboard/**`** (gồm file mồ côi `ShopDashboardPage.tsx` 2.982 dòng).

**Checklist từng bước:**
- [ ] **Bước 1:** Dựng `src/domains/reporting/*` (báo cáo tổng hợp + giao dịch + thông báo).
- [ ] **Bước 2:** Xây `SchedulePage.tsx` (`RentalStockCalendarTab` + `FittingCalendarTab` nối thẳng `WalkInPosDrawer`).
- [ ] **Bước 3:** Xây `FinancePage.tsx` (tách bạch Doanh thu vs Cọc, ẩn Doanh thu với `SHOP_STAFF`).
- [ ] **Bước 4:** Xây `CustomersStaffPage.tsx` (3 Role cố định, mời nhân viên qua email) và `ShopSettingsPage.tsx` (khớp `V10`).
- [ ] **Bước 5:** Cập nhật `dashboard.routes.tsx` và xóa sạch thư mục cũ `frontend/src/features/shop-dashboard/`.

**Cổng kiểm chứng (`Gate RD-09`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi; `rg "features/shop-dashboard|DashboardSubpagePlaceholder" frontend/src/app/router/dashboard.routes.tsx` → 0 kết quả.
- Demo tay:
  1. Duyệt đủ 7 mục Sidebar Dashboard → 0 trang Placeholder.
  2. Vào `/schedule?tab=fittings` → bấm `Tạo đơn thuê tại quầy` trên 1 lịch hẹn thấy `WalkInPosDrawer` tự điền sẵn Tên + SĐT khách.
  3. Chuyển role sang `SHOP_STAFF` → tab Nhân sự, trang Cài đặt và thẻ Doanh thu tổng bị ẩn đúng quy tắc.

---

### `RD-10` — Storefront Catalog (`StorefrontHomePage`, `ProductListPage`, `ProductDetailPage`) & Sửa Lỗi Lộ Đơn

- **Phụ thuộc:** `RD-03`, `RD-08` | **Song hành BE:** Phase 3 BE (`V11`)
- **Mục tiêu:** Khóa ngay lỗ hổng bảo mật trên `StorefrontLayout` (đang hiển thị đơn thuê của mọi khách khác), thiết kế Storefront thời trang chuẩn mobile-first, và xây **Trang Chi tiết Sản phẩm (`ProductDetailPage`)** cho phép khách chọn Size + Ngày nhận/trả để xem ngay **số lượng còn trống & báo giá thuê** hoặc chuyển sang **Mua sở hữu**.

**Files:**
- Sửa:
  - `frontend/src/app/layouts/StorefrontLayout.tsx` — **XÓA hoàn toàn đoạn lọc `storeState.orders` của khách khác trong Drawer Header**; thu gọn thành Header boutique thanh lịch (Logo/Tên shop, Menu *Khám phá / Sản phẩm / Hẹn thử đồ*, nút *Đơn của tôi* và *Giỏ mua*) + **Thanh điều hướng đáy Mobile (`< 640px`, 4 nút chạm ngón cái + `safe-area`)**: `Khám phá` · `Sản phẩm` · `Thử đồ` · `Đơn & Giỏ`, bọc trong `<TenantThemeScope accentColor={shop.accentColor}>`.
  - `frontend/src/app/router/storefront.routes.tsx` — khai báo route `/shop/:slug`, `/shop/:slug/products`, `/shop/:slug/products/:productId`, `/shop/:slug/fitting`, `/shop/:slug/checkout/rent`, `/shop/:slug/checkout/buy` (giữ redirect `/shop/:slug/catalog` → `../products`).
- Tạo mới trong `frontend/src/features/storefront/`:
  - `home/StorefrontHomePage.tsx` — Editorial Hero (`font-display`) giới thiệu shop + 2 CTA rõ (`Xem Bộ Sưu Tập` và `Đặt Lịch Thử Đồ`), dải sản phẩm nổi bật, khối minh bạch quy trình thuê 3 bước (Chọn mẫu & cọc 30% → Nhận đồ & cọc thế chân → Trả đồ nhận lại cọc ngay).
  - `catalog/StorefrontProductCard.tsx` — thẻ ảnh `3:4` tinh tế, badge phân biệt *Cho thuê* / *Có bán*, hiển thị rõ giá thuê từ `X ₫/ngày` và giá bán (nếu có).
  - `catalog/ProductListPage.tsx` — `SegmentedControl` (`Tất cả` · `Cho thuê` · `Mua sở hữu`), bộ lọc Danh mục / Size / Sắp xếp giá, và lưới sản phẩm dùng `catalogApi.getStorefrontProducts(slug)` (chỉ hiện sản phẩm `isPublished = true`).
  - `catalog/ProductDetailPage.tsx` (`/shop/:slug/products/:productId`):
    - Cột trái: Thư viện ảnh lớn `3:4`, bảng số đo thực tế (cm) theo size, và khối **Phụ kiện đi kèm miễn phí** (`includedAccessories`).
    - Cột phải (`RentVsBuyPanel.tsx`): `SegmentedControl` chuyển giữa **`Thuê theo ngày`** và **`Mua sở hữu`** (tự ẩn tab nào sản phẩm không hỗ trợ):
      - **Tab Thuê:** chọn Biến thể (Size / Màu) + chọn Ngày Nhận / Ngày Trả → gọi `catalogApi.getStorefrontRentalAvailability(slug, productId, { pickupAt, returnDueAt })` dùng **`AbortController`** hủy request cũ → hiển thị trạng thái tồn tức thì (**`Còn X chiếc trống`** màu xanh, **`Hết mẫu ngày này`** màu xám khóa nút đặt), chọn số lượng (`1..availableQty`), hiển thị `MoneySummaryList` tách rõ: *Tiền thuê (`base + ngày thêm`)* · *Đặt trước 30% giữ chỗ* · *Tiền cọc thế chân (hoàn lại khi trả)*, cùng 2 nút **`Đặt Thuê Ngay`** (chuyển `/shop/:slug/checkout/rent`) và **`Hẹn Giờ Thử Mẫu Này`** (chuyển `/shop/:slug/fitting?variantId=...`).
      - **Tab Mua:** chọn Size/Màu → hiển thị tồn `saleStock.availableQty`, giá bán (và giá gạch ngang `compareAtSalePrice` nếu có) + nút **`Thêm Vào Giỏ Mua`**.
    - Trên Mobile (`< 640px`): thanh CTA dính đáy hiện tổng tiền và nút hành động chính.
- Xóa:
  - File mồ côi `frontend/src/features/storefront/pages/StorefrontPage.tsx` (1.343 dòng) và 2 view cũ `StorefrontHomeView.tsx`, `StorefrontCatalogView.tsx`.

**Checklist từng bước:**
- [ ] **Bước 1:** Làm sạch `StorefrontLayout.tsx` (xóa hoàn toàn hiển thị đơn khách khác, dựng Mobile Bottom Nav 4 mục có `safe-area`).
- [ ] **Bước 2:** Xây `StorefrontHomePage.tsx`, `StorefrontProductCard.tsx`, `ProductListPage.tsx`.
- [ ] **Bước 3:** Xây `ProductDetailPage.tsx` & `RentVsBuyPanel.tsx` có `AbortController` kiểm tra tồn trống theo ngày và truyền `?variantId=...` sang trang Hẹn thử đồ.
- [ ] **Bước 4:** Cập nhật `storefront.routes.tsx` và xóa `StorefrontPage.tsx` + 2 file `*View.tsx` cũ.

**Cổng kiểm chứng (`Gate RD-10`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi; `rg "features/dashboard" frontend/src/features/storefront` → **0 kết quả**.
- Demo tay ở màn hình `390×844` (Mobile) và `1440px`:
  1. Mở `/shop/aurora-boutique` → không còn lộ đơn của khách khác trên Header/Drawer.
  2. Vào `/shop/aurora-boutique/products/:id` → đổi ngày nhận/trả thấy cập nhật ngay `Còn X chiếc trống` và giá thuê; bấm `Hẹn Giờ Thử Mẫu Này` chuyển sang `/fitting?variantId=...`.

---

### `RD-11` — `RentCheckoutPage` (Hold 15p + Báo CK), `FittingBookingPage` (Chọn Khung Giờ Trống) & `CustomerOrdersPage`

- **Phụ thuộc:** `RD-07`, `RD-10` | **Song hành BE:** Phase 4 & Phase 5 BE (`V12`, `V6`)
- **Mục tiêu:** Hoàn thiện trọn trải nghiệm chuyển đổi của khách hàng: đặt giữ chỗ thuê 15 phút & báo chuyển khoản 30%, trang **Đặt lịch hẹn thử đồ hiển thị lưới khung giờ trống theo sức chứa phòng thử** (không cần đăng nhập), và trang khách hàng tự theo dõi đơn & tiền cọc.

**Files:**
- Tạo mới trong `frontend/src/features/storefront/booking/`:
  - `RentCheckoutPage.tsx` (`/shop/:slug/checkout/rent`):
    - **Bắt buộc đăng nhập (`AppUser`):** nếu chưa login, tự lưu draft đơn thuê vào `sessionStorage` và chuyển hướng `/login?redirect=/shop/:slug/checkout/rent`, quay lại tự khôi phục.
    - Bước 1 — Xác nhận thông tin: tóm tắt mẫu, size, số lượng, ngày nhận → trả, chọn Nhận tại tiệm / Giao tận nơi (nhập địa chỉ, cộng phí ship / freeship theo `shop_settings`), ô ghi chú số đo (`alterationNote`), `MoneySummaryList` tách rõ Tiền thuê / Cọc đặt trước 30% / Cọc thế chân.
    - Bước 2 — Giữ chỗ & Chuyển khoản 30%: gửi `POST /v1/storefront/shops/{slug}/rental-orders` kèm `Idempotency-Key` (nếu nhận `409 INSUFFICIENT_RENTAL_STOCK`, giữ nguyên form và báo rõ số chiếc còn trống để khách giảm số lượng/đổi ngày). Khi tạo thành công:
      - Hiện đồng hồ đếm ngược **`15:00`** (`formatCountdownMs`), thông tin tài khoản ngân hàng của shop (`bank_account_info`) kèm nút **Copy STK** và **Copy nội dung CK** (mã đơn `publicCode`).
      - Ô nhập mã giao dịch / biên lai + nút chính **`Tôi Đã Chuyển Khoản`** (`POST /v1/me/rental-orders/{id}/report-transfer`) → chuyển ngay sang màn hình xác nhận xanh dương: *"Đã ghi nhận báo chuyển khoản — Cửa hàng đang đối soát sao kê để xác nhận đơn của bạn."*
  - **`FittingBookingPage.tsx` (`/shop/:slug/fitting`) — Không bắt đăng nhập:**
    1. **Thanh chọn Ngày thử đồ:** dải chọn nhanh 14 ngày tới (từ hôm nay) + ô chọn ngày bất kỳ → tự gọi `fittingApi.getStorefrontSlots(slug, date)` (`GET /v1/storefront/shops/{slug}/fitting-slots?date=YYYY-MM-DD`).
    2. **Lưới Khung Giờ Trống trực quan (`SlotGrid`):** hiển thị từng khung giờ mở cửa của shop (30p hoặc 60p):
       - Còn chỗ (`isAvailable === true`): nền sáng, hiện rõ giờ và số chỗ còn lại — ví dụ **`09:00 – 09:30`** / **`Còn 2 chỗ`**, bấm chọn nổi viền `primary`.
       - Hết chỗ hoặc đã qua giờ (`isAvailable === false`): nền xám mờ, `disabled`, nhãn **`Đã kín chỗ`** hoặc **`Đã qua giờ`**.
    3. **Form đặt lịch gọn 30 giây:** Họ tên*, Số điện thoại*, Email (tùy chọn), bộ chọn các mẫu muốn thử (tự chọn sẵn mẫu từ query `?variantId=...` nếu khách bấm sang từ PDP), Ghi chú → ghi chú minh bạch *"Lịch hẹn giữ phòng thử cho bạn, không giữ trước tồn kho thuê"*.
    4. Gửi `POST /v1/storefront/shops/{slug}/fitting-appointments`: nếu nhận **`409 FITTING_SLOT_FULL`** tự động tải lại lưới khung giờ trống để khách chọn giờ khác (không xóa tên/SĐT); nếu nhận **`429`** hiện thông báo nhẹ tránh spam. Thành công hiện **Phiếu xác nhận lịch hẹn thử đồ** (Ngày, Khung giờ, Địa chỉ & Hotline shop, danh sách mẫu đăng ký thử).
- Tạo mới trong `frontend/src/features/storefront/customer-orders/`:
  - `CustomerOrdersPage.tsx` (`/account/orders` — bọc `<ProtectedRoute>`): 2 tab `Đơn Cho Thuê` | `Đơn Mua Hàng`, bấm vào xem chi tiết tiến độ đơn, mã đơn, số tiền thuê đã thanh toán, số tiền cọc đang giữ và biên lai tất toán/hoàn cọc khi `COMPLETED`.
- Sửa:
  - `frontend/src/app/router/storefront.routes.tsx` & `frontend/src/app/router/AppRouter.tsx` — gắn `RentCheckoutPage`, `FittingBookingPage`, `CustomerOrdersPage` (xóa hoàn toàn `DashboardSubpagePlaceholder` khỏi Storefront).

**Checklist từng bước:**
- [ ] **Bước 1:** Xây `RentCheckoutPage.tsx` (lưu/khôi phục draft khi redirect login, đếm ngược `15:00`, Copy STK, `report-transfer`, xử lý `409`).
- [ ] **Bước 2:** Xây `FittingBookingPage.tsx` với dải chọn 14 ngày, lưới khung giờ trống theo `remainingSeats`, tự pre-select `?variantId=...`, xử lý `409 FITTING_SLOT_FULL` & `429`, không bắt login.
- [ ] **Bước 3:** Xây `CustomerOrdersPage.tsx` hiển thị minh bạch đơn thuê/mua và trạng thái tiền cọc.
- [ ] **Bước 4:** Cập nhật `storefront.routes.tsx` & `AppRouter.tsx`.

**Cổng kiểm chứng (`Gate RD-11`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay:
  1. Mở ẩn danh (chưa login) vào `/shop/aurora-boutique/fitting` → chọn ngày mai → thấy lưới khung giờ trống hiển thị `Còn X chỗ` / `Đã kín` → chọn 1 khung giờ trống, nhập Tên + SĐT → đặt lịch thành công và thấy phiếu xác nhận.
  2. Vào PDP bấm `Đặt Thuê Ngay` → hoàn tất đặt giữ chỗ `15:00` → nhập mã GD bấm `Tôi Đã Chuyển Khoản` → xem lại đơn trong `/account/orders`.

---

### `RD-12` — Bán Hàng Cơ Bản (`domains/sales`), Chuông Thông Báo, `MarketingHomePage` & `PlatformAdmin` Gọn + Dọn Shim

- **Phụ thuộc:** `RD-07`, `RD-09`, `RD-10` | **Song hành BE:** Phase 2 & Phase 6 BE (`V13`, `V9`)
- **Mục tiêu:** Khép kín phân hệ Bán hàng cơ bản trên cả Storefront & Dashboard, nối chuông thông báo `notifications` vào TopBar, redesign gọn trang chủ B2B SaaS `/` và cổng quản trị `/platform` (`ACTIVE` / `SUSPENDED`), đồng thời dọn sạch các file shim cũ hoàn tất 100% kiến trúc 5 tầng.

**Files:**
- Tạo mới trong `frontend/src/domains/sales/`:
  - `sales.types.ts` — `SaleCartItem`, `SaleOrderStatus` (`'PENDING_PAYMENT' | 'PAID' | 'COMPLETED' | 'CANCELLED' | 'EXPIRED'`), `SaleOrderDto`, `SaleCheckoutPayload`, `PosSalePayload`.
  - `saleCart.store.ts` — quản lý giỏ mua hàng cô lập theo `shopSlug` trong `localStorage` (`dx_sale_cart_${shopSlug}` — không khóa kho tại giỏ, phát event đồng bộ badge số lượng trên `StorefrontLayout`).
  - `sales.api.ts` — `checkoutStorefrontSale` (`POST /v1/storefront/shops/{slug}/sale-orders/checkout`), `createPosSale` (`POST /v1/shops/{shopId}/sale-orders/pos`), `listSaleOrders`, `confirmSalePayment` (`POST .../confirm-payment`), `completeSaleOrder` (`POST .../complete`), `cancelSaleOrder` (`POST .../cancel`).
  - `index.ts`.
- Tạo mới trong `frontend/src/features/storefront/cart-sales/`:
  - `SaleCartDrawer.tsx` — `<Drawer size="md" mobileSheet>` gắn vào nút Giỏ mua của `StorefrontLayout` (tăng/giảm/xóa món, hiển thị ngưỡng freeship `free_shipping_threshold`, nút `Tiến hành đặt mua`).
  - `SaleCheckoutPage.tsx` (`/shop/:slug/checkout/buy` — bắt buộc login): chọn Nhận tại tiệm / Giao hàng, tạo đơn giữ tồn bán **`30 phút`**, hiện thông tin chuyển khoản + báo đã chuyển khoản.
- Tạo mới trong `frontend/src/features/dashboard/orders/`:
  - `SaleOrdersTab.tsx` — gắn vào tab `Đơn Bán Hàng` của `OrdersPage.tsx`: danh sách đơn bán, Drawer xử lý (`Xác nhận đã nhận tiền → PAID` trừ `sale_stock`, `Đánh dấu đã giao → COMPLETED`, `Hủy đơn`) + `PosSaleDrawer.tsx` bán nhanh tại quầy.
- Sửa:
  - `frontend/src/app/layouts/ShopDashboardLayout.tsx` — nối chuông thông báo `DashboardTopBar` với `reportingApi.listNotifications()` & `markNotificationRead()`.
  - `frontend/src/features/marketing/pages/MarketingHomePage.tsx` — redesign gọn chuẩn B2B SaaS bán phần mềm cho chủ tiệm thời trang (Hero rõ giá trị Lean No-QR: *Quản lý cho thuê theo size/ngày · Đặt lịch thử đồ chọn khung giờ trống · Thu chi & Cọc 1 bước*, 1 CTA chính `Dùng thử 14 ngày`, bảng giá gọn).
  - `frontend/src/features/platform/{PlatformOverviewPage,PlatformTenantsPage}.tsx` & `platform.routes.tsx` — thay toàn bộ `PlatformSubpagePlaceholder` bằng trang Quản lý Cửa hàng Tenants gọn nhẹ (`GET /v1/platform/shops`, bật/tắt `ACTIVE` ↔ `SUSPENDED` qua `AuditConfirmDialog`, xóa mọi nút `alert()`).
- Dọn dẹp cuối cùng (Kiến trúc 5 tầng sạch 100%):
  - Xóa các file/thư mục shim cũ không còn caller: `frontend/src/shared/components/ui/index.ts`, `frontend/src/shared/demo/demo-store.ts`, `frontend/src/features/auth/context/AuthContext.tsx`, `frontend/src/features/auth/types/auth.types.ts`, `frontend/src/features/shop-onboarding/`, và `frontend/src/shared/patterns/QrScannerInput.tsx` (không dùng trong Lean No-QR).

**Checklist từng bước:**
- [ ] **Bước 1:** Dựng `src/domains/sales/*` + `SaleCartDrawer.tsx` + `SaleCheckoutPage.tsx` (cách ly theo `shopSlug`, hold `30p`).
- [ ] **Bước 2:** Xây `SaleOrdersTab.tsx` + `PosSaleDrawer.tsx` gắn vào `OrdersPage.tsx`.
- [ ] **Bước 3:** Nối chuông thông báo `notifications` trên `ShopDashboardLayout.tsx`.
- [ ] **Bước 4:** Redesign gọn `MarketingHomePage.tsx` và hoàn thiện `/platform` (`ACTIVE` / `SUSPENDED`), xóa toàn bộ `PlatformSubpagePlaceholder` và `alert()`.
- [ ] **Bước 5:** Rà soát bằng `rg` các luật phụ thuộc 5 tầng và xóa toàn bộ shim cũ + `QrScannerInput.tsx`.

**Cổng kiểm chứng (`Gate RD-12` — Khép kín Toàn bộ Redesign FE):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → **0 lỗi, 0 cảnh báo chunk `> 500 kB`**.
- Kiểm tra kiến trúc bằng `rg`:
  - `rg "features/dashboard" frontend/src/features/storefront` → **0 kết quả**.
  - `rg "devtools/demo-store" frontend/src/features` → **0 kết quả** (chỉ `domains/*` được fallback).
  - `rg "alert\(|SubpagePlaceholder" frontend/src` → **0 kết quả**.
- Demo tay: Test trọn 4 cổng (`/`, `/shop/:slug`, `/dashboard/:shopSlug`, `/platform`) ở cả Desktop `1440px` và Mobile `390px`.

---

### `RD-13` — Production Cutoff: Xóa Sạch `devtools/`, Vá Contract & Luồng Email / Reset / Invite `[NEXT — Phase 8]`

- **Chi tiết thực thi đầy đủ:** Xem Tasks **`H-05`**, **`H-06`**, **`H-07`** và mục FE trong **`H-08`** tại [DipXinh_Phase8_Hardening_Email_Production_Plan.md](./DipXinh_Phase8_Hardening_Email_Production_Plan.md).
- **Trọng tâm:**
  1. Xóa hoàn toàn `frontend/src/devtools/`, `shared/http/demoFallback.ts`, `shared/api/shop.api.ts`, `shared/model/domain.ts`; chuyển sang kiến trúc 4 tầng production thuần (`app / domains / features / shared`).
  2. Gỡ toàn bộ phụ thuộc `demoStore`/`DEMO_ACCOUNTS`/`aurora-boutique` ở `app/` & `domains/`, xóa nút Demo ở `AccessDeniedPage` và cửa hậu `?role=PLATFORM_ADMIN` ở `PlatformRoleGuard`, nối `QuickLookupDialog` (`⌘K`) sang API thật.
  3. Vá `client.ts` (`202` empty body, `401` loop, `failedQueue` deadlock, `AbortError`, `upload` multipart), vòng lặp vô hạn `ShopSelectorPage`, `switchShop` cập nhật role, contract `recordedAt` / `logout-all` / `change-password` / `shopBankAccountInfo`, phí ship `RentCheckoutPage`/`PosSaleDrawer`/`SaleCartDrawer`, múi giờ local ở `TodayDeskPage`/`FinancePage`, và RBAC UI `STAFF`.
  4. Bổ sung 3 màn hình: `VerifyEmailPage` (`/verify-email`), `ResetPasswordPage` (`/reset-password`), `AcceptInvitationPage` (`/invitations/accept`).

---

## 6. Quy Trình Chuẩn Mỗi Khi Thực Thi 1 Task `RD-xx`

1. Đọc kỹ mục `RD-xx` tương ứng trong tài liệu này và đối chiếu DTO/endpoint của Phase Backend liên quan trong [DipXinh_Phased_BE_FE_Implementation_Plan.md](./DipXinh_Phased_BE_FE_Implementation_Plan.md).
2. Code gọn từng file theo checklist (`- [ ]`), giữ mỗi file `< 350 dòng`, không dùng HEX thô, tuân thủ luật phụ thuộc 5 tầng.
3. Chạy `npm --prefix frontend run typecheck && npm --prefix frontend run build` và kiểm chứng theo Gate của task.
4. Đánh dấu `[x]` và **DONE** trong tài liệu này, **cập nhật `.agents/memory/PROJECT_STATE.md`**, rồi commit riêng đúng file của task đó và push lên **`origin/LongTH_FE`**.
