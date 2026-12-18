# DipXinh Part 3 — Operations Hardening, RBAC, SaaS Subscription Enforcement & Financial Accuracy Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close every remaining P1/P2 business-logic gap across Financial Accounting, SaaS Subscription Lifecycle, RBAC & Multi-Shop Auth, Operations/Fitting/CRM, and Platform Security/Notifications so DipXinh operates cleanly at multi-shop production scale.

**Architecture:** Introduce forward migration `V18__sale_refunds_and_ops_hardening.sql` to record explicit sale refund cash-outfields (`refunded_amount`, `refunded_at`, `refund_method` on `sale_orders`), product soft-archive (`archived_at` on `products`), and CRM metadata (`crm_notes`, `risk_flag`, `created_at`, `updated_at` on `customer_profiles`). Add a scheduled `SubscriptionExpirationJob` + runtime subscription guard in `TenantGuard`, refine `SUSPENDED` shop access to preserve read + return/deposit-refund operations, tighten financial RBAC (`MANAGER` for fee waivers & paid-order cancellations; `OWNER` for bank account changes), and add scheduled overdue rental reminders + complete transactional email coverage.

**Tech Stack:** Java 21, Spring Boot (Spring Modulith), Flyway (`V18`), PostgreSQL 17, JUnit 5 + Testcontainers, React 19, TypeScript, Vite 8, Tailwind CSS v4.

**Spec:** Full project audit report (`2026-12-17`) & user-approved 3-part remediation plan ("Phần 3: Siết chặt nghiệp vụ vận hành, RBAC, Gói SaaS & Tài chính"). Depends on Part 1 & Part 2 (`V17`).

---

## Global Constraints

- **Database immutability:** Do NOT modify `V1–V17`. All schema additions go into `V18__sale_refunds_and_ops_hardening.sql`.
- **Spring Modulith & Hexagonal boundaries:** Keep exactly **10** modules in `ArchitectureTest`.
- **Accounting Integrity (Non-Negotiable):**
  - Historical closed-period cash-in MUST NEVER vanish retroactively when a `PAID`/`COMPLETED` sale order is cancelled later — original `paid_at` stays as cash-in, and cancellation records an explicit `OUT` refund row on `refunded_at`.
  - `ShopAnalyticsResponse.byChannel` sum MUST reconcile with `kpis.totalRevenue` (same cash-basis period & including forfeited advances).
  - Do NOT clamp negative net period revenue (`rentalPaid - advanceRefunded`) to `0` so multi-month totals never overstate revenue.
- **Customer Deposit Protection on `SUSPENDED` / `RESTRICTED` Shops:**
  - `GRACE_PERIOD` / `RESTRICTED` / `SUSPENDED` MUST block creating *new* orders/products/invitations, while ALWAYS allowing staff to read existing orders, accept garment returns (`return-and-settle`), and refund customers' held security deposits!

## Review Focus

1. **Cross-Period Sale Cancellation Accounting:** Paying a sale on Day 1 and cancelling/refunding it on Day 5 MUST keep Day 1's cash-in intact AND show an `OUT` (`SALE_REFUND`) entry on Day 5 in `ShopCashflowLedgerService` and `ShopReportingService`.
2. **Expired Subscription Enforcement Without Locking Customer Refunds:** When `shop_subscriptions.ends_at < now`, `SubscriptionExpirationJob` transitions to `GRACE_PERIOD` (7 days) then `RESTRICTED`; under `RESTRICTED` or `SUSPENDED`, `POST .../walk-in` and `POST .../products` return `403 SUBSCRIPTION_RESTRICTED` / `SHOP_SUSPENDED`, while `POST .../return-and-settle` and `GET .../rental-orders` STILL succeed (`200 OK`).
3. **Financial RBAC & Multi-Shop Role Resolution:** `STAFF` passing `lateFee < suggestedLateFee` without `MANAGER` approval OR cancelling a `CONFIRMED` rental order MUST return `403`; `MANAGER` attempting to alter `bankAccountInfo` MUST return `403 OWNER_REQUIRED`; a user who is `STAFF` in Shop A and `OWNER` in Shop B refreshing `/dashboard/shop-b/finance` MUST see Shop B's Finance page cleanly.
4. **Auth Brute-Force & Bootstrap Admin Safety:** Calling `POST /v1/auth/forgot-password` twice within 60s for the same email MUST return `429`; `PlatformUserService` MUST recognize `PLATFORM_ADMIN_BOOTSTRAP_EMAIL` as protected (`isPlatformAdmin = true`, cannot be locked/logged out by another admin).
5. **Email HTML Escaping & Outbox Retry Reset:** Special characters (`<script>`, `<b>`) in customer/shop names MUST be HTML-escaped in every outbox email; retrying a `FAILED` outbox event MUST reset `attempts = 0`.

---

## File Structure Overview

### Database
- **Create:** `backend/src/main/resources/db/migration/V18__sale_refunds_and_ops_hardening.sql` — Add `refunded_amount`, `refunded_at`, `refund_method` on `sale_orders`; add `archived_at` on `products`; add `crm_notes`, `risk_flag`, `created_at`, `updated_at` on `customer_profiles`; add `overdue_notified_at` on `rental_orders` (to avoid duplicate overdue emails).

### Backend (`backend/src/main/`)
- **Modify:** `java/com/dipxinh/sales/internal/application/service/SaleOrderService.java` & `SaleOrderEntity.java` — Record `refundedAmount`, `refundedAt`, `refundMethod` when cancelling `PAID`/`COMPLETED` orders; add `rejectTransfer` / verification timeout handling; send cancellation & completion emails.
- **Modify:** `java/com/dipxinh/reporting/internal/application/service/ShopCashflowLedgerService.java`, `ShopReportingService.java`, `PlatformReportingService.java` — Include `SALE_REFUND` (`OUT`) on `refunded_at` while keeping historical `paid_at` cash-in; reconcile `byChannel` with cash-basis `totalRevenue`; remove `GREATEST(0, ...)` clamping on net rental revenue; bound `depositsDueNext7Days` with `return_due_at >= now`; reset `attempts = 0` in `retryOutboxEvent`; return `beforeData`/`afterData` in `getAuditLogs`.
- **Create:** `java/com/dipxinh/identity/internal/application/service/SubscriptionExpirationJob.java` — `@Scheduled` hourly job transitioning expired `TRIALING`/`ACTIVE` → `GRACE_PERIOD` (7 days) → `RESTRICTED`.
- **Modify:** `java/com/dipxinh/identity/api/TenantGuard.java` & `DefaultTenantGuard.java` & `DefaultShopDirectory.java` — Add `requireWritableSubscription(shopId, actorUserId, minRole)` for new-creation endpoints (blocks `RESTRICTED`/`CANCELLED`/`SUSPENDED`); allow `SUSPENDED` shops read + existing-order settlement access via `requireRoleAllowingSuspendedReadOrSettlement(...)`; keep storefront blocked for `RESTRICTED`/`SUSPENDED`.
- **Modify:** `java/com/dipxinh/identity/internal/application/service/ShopSettingsService.java`, `ShopStaffService.java`, `PlatformShopService.java`, `PlatformUserService.java`, `AuthService.java` — Require `OWNER` + `audit_logs` to change `bankAccountInfo`; fix `staff_limit >= 0` check in `enforceStaffLimitForNewActiveMember`; persist `reason` in `PlatformShopService.updateShopStatus`; include `bootstrapAdminEmail` in `PlatformUserService`; add 60s email cooldown + IP rate limit on `forgot-password`, `login`, `register`.
- **Modify:** `java/com/dipxinh/catalog/internal/application/service/ProductService.java` & `ProductController.java` — Add `DELETE /v1/shops/{shopId}/products/{productId}` (soft-archive `archived_at` when no active orders, excluded from `product_limit` count).
- **Modify:** `java/com/dipxinh/booking/internal/application/service/RentalBookingService.java` & `ShopRentalOrderController.java` — Enforce `MANAGER` role to waive suggested `lateFee` (with `audit_logs`) and to cancel `CONFIRMED` orders; add separate `extraChargeMethod` on `ReturnAndSettleRequest`; add `POST .../reject-transfer` and `PATCH .../rental-orders/{orderId}` (pre-handover edit of dates/notes/address while `CONFIRMED`); add `PUT /v1/shops/{shopId}/customers/{customerId}` (edit contact, `measurements`, `crmNotes`, `riskFlag`); fix N+1 in `mapOrdersWithRelations` (batch load assigned units) + add pagination params; add `RentalOverdueReminderJob` (`@Scheduled` daily/hourly) sending overdue email + staff `IN_APP` notification once per order.
- **Modify:** `java/com/dipxinh/operations/internal/application/service/FittingService.java` & `ShopFittingController.java` — Add `POST /v1/shops/{shopId}/fitting-appointments` (staff create from Dashboard) and `PATCH .../fitting-appointments/{id}/reschedule`; return garment rental conflict warning flags when selected variants are booked/OUT on fitting date; send email on fitting cancellation.
- **Create:** `java/com/dipxinh/shared/util/HtmlEscapeUtils.java` — Central HTML escaper used across all email builders (`SaleOrderService`, `RentalBookingService`, `FittingService`, `ShopStaffService`, `AuthService`).
- **Test:** `backend/src/test/java/com/dipxinh/Part3OpsRbacFinanceIntegrationTest.java` & update `FlywayMigrationTest.java` to expect 18 migrations.

### Frontend (`frontend/src/`)
- **Modify:** `app/layouts/ShopDashboardLayout.tsx` & `app/layouts/components/QuickLookupDialog.tsx` — Resolve `currentRole` from the active URL `:shopSlug` shop (`mapShopRoleCode(shop.roleCode)`) instead of `user.role`; redirect cleanly if `:shopSlug` doesn't exist; show clear `SUSPENDED` / `RESTRICTED` banner without swallowing 403 silently; add 45s periodic polling for notifications; hide Finance shortcut for `SHOP_STAFF` and add Sale Orders (`DXS-`) search to `QuickLookupDialog`.
- **Modify:** `features/dashboard/orders/RentalOrderDetailDrawer.tsx` & `SaleOrdersTab.tsx` — Add `OUT_OF_SERVICE` & per-unit notes on return; add `extraChargeMethod` selector when `customerMustPayExtra > 0`; expose `refundAdvance` / `refundMethod` for `MANAGER+` on cancel; add `"Từ chối chứng từ"` button on `AWAITING_VERIFICATION`; display `settlementNote`, `cancelReason`, `handedOverAt`, `returnedAt`; add `ConfirmDialog` + `refundMethod` when cancelling `PAID`/`COMPLETED` sales; add `EXPIRED` filter chip in `OrdersPage.tsx`.
- **Modify:** `features/dashboard/inventory/RentalUnitsDrawer.tsx` & `InventoryPage.tsx` — Add `ConfirmDialog` before retiring a physical unit; add Archive/Delete button for unused products; show `inventory_movements` in Rental Stock tab too.
- **Modify:** `features/dashboard/schedule/FittingCalendarTab.tsx` & `SchedulePage.tsx` — Add `"Tạo lịch thử đồ"` drawer & `"Đổi giờ hẹn"` action for staff; show garment conflict badge if a variant is booked/OUT on fitting day; pass ALL tried variants into `WalkInPosDrawer` (not just `items[0]`).
- **Modify:** `features/dashboard/customers-staff/CustomersStaffPage.tsx` — Hide `MANAGER` disable/revoke actions when `currentRole === 'SHOP_MANAGER'`; honor `?customer=<id>` query param; show **3 tabs** in Customer Drawer (Đơn Thuê / Đơn Mua / Lịch Thử filtered by `customerId`) + editable `measurements`, `crmNotes`, `riskFlag`.
- **Modify:** `features/platform/PlatformTenantsPage.tsx` & `PlatformSystemPage.tsx` — Forward `AuditConfirmDialog` `reason` to `updateShopStatus`; render `beforeData`/`afterData` expandable details in Audit Log table.

---

## Tasks

### Task 1: Database Migration `V18` & Sale Refund Accounting + Reporting Reconciliation

**Files:**
- Create: `backend/src/main/resources/db/migration/V18__sale_refunds_and_ops_hardening.sql`
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/infrastructure/entity/SaleOrderEntity.java` & `SaleOrderService.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/application/service/ShopCashflowLedgerService.java`, `ShopReportingService.java`, `PlatformReportingService.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/dto/ReturnAndSettleRequest.java` & `RentalBookingService.java`
- Modify: `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`

**Interfaces:**
- Produces: `POST /v1/shops/{shopId}/sale-orders/{orderId}/cancel` accepts optional `refundMethod` (`CASH` | `BANK_TRANSFER`, defaults to original `paymentMethod`), sets `refunded_amount = paid_amount`, `refunded_at = now`, `refund_method`.
- Produces: `ReturnAndSettleRequest.extraChargeMethod` (`CASH` | `BANK_TRANSFER`) separate from `refundMethod`.

- [ ] **Step 1: Write `V18__sale_refunds_and_ops_hardening.sql`**
  - `ALTER TABLE sale_orders ADD COLUMN refunded_amount numeric(14,2) NOT NULL DEFAULT 0 CHECK (refunded_amount >= 0), ADD COLUMN refunded_at timestamptz, ADD COLUMN refund_method varchar(24) CHECK (refund_method IS NULL OR refund_method IN ('CASH', 'BANK_TRANSFER'));`
  - `ALTER TABLE products ADD COLUMN archived_at timestamptz;`
  - `ALTER TABLE customer_profiles ADD COLUMN crm_notes text, ADD COLUMN risk_flag varchar(24) NOT NULL DEFAULT 'NONE' CHECK (risk_flag IN ('NONE', 'VIP', 'WATCHLIST', 'BLACKLIST')), ADD COLUMN created_at timestamptz NOT NULL DEFAULT now(), ADD COLUMN updated_at timestamptz NOT NULL DEFAULT now();`
  - `ALTER TABLE rental_orders ADD COLUMN overdue_notified_at timestamptz;`
- [ ] **Step 2: Record explicit sale refunds & reconcile all reporting queries**
  - Update `SaleOrderService.cancelOrder`: when cancelling `PAID`/`COMPLETED`, record `refundedAmount = order.getPaidAmount()`, `refundedAt = now`, `refundMethod`.
  - Update `ShopCashflowLedgerService` & `ShopReportingService` & `PlatformReportingService`:
    - Count `sale_orders` cash-in whenever `paid_at IS NOT NULL` (even if later cancelled!) and add `SALE_REFUND` (`OUT`) rows on `refunded_at` when `refunded_amount > 0`.
    - Compute `byChannel` from the same cash-basis dataset (`payment_transactions` joined to `rental_orders.channel` + `sale_orders` net of `refunded_amount`) so `byChannel` sums identically to `kpis.totalRevenue`.
    - Remove `.max(BigDecimal.ZERO)` / `GREATEST(0, ...)` clamping on net rental revenue.
    - Add `AND return_due_at >= :nowTs` lower bound to `depositsDueNext7Days`.
  - Update `RentalBookingService.returnAndSettleOrder` to pass `request.extraChargeMethod()` (fallback `CASH`) to `EXTRA_CHARGE` recording.
- [ ] **Step 3: Verify `FlywayMigrationTest` (18 migrations) & cashflow reconciliation tests**
  Run: `cd backend && ./mvnw test -Dtest=FlywayMigrationTest,DashboardReportingIntegrationTest,Part3OpsRbacFinanceIntegrationTest`
  Expected: PASS.

---

### Task 2: Backend — SaaS Subscription Expiration Enforcement, `SUSPENDED` Settlement Access & Product Archive

**Files:**
- Create: `backend/src/main/java/com/dipxinh/identity/internal/application/service/SubscriptionExpirationJob.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/api/TenantGuard.java` & `DefaultTenantGuard.java` & `DefaultShopDirectory.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/ShopStaffService.java`
- Modify: `backend/src/main/java/com/dipxinh/catalog/internal/application/service/ProductService.java` & `ProductController.java`

**Interfaces:**
- Produces:
  - `TenantGuard.requireActiveSubscriptionForCreate(UUID shopId, UUID userId, ShopRoleCode minRole)` — rejects `RESTRICTED`, `CANCELLED`, or `SUSPENDED` shops (`403 SUBSCRIPTION_RESTRICTED` / `403 SHOP_SUSPENDED`).
  - `TenantGuard.requireRoleAllowingSuspendedSettlement(UUID shopId, UUID userId, ShopRoleCode minRole)` — permits reads, `return-and-settle`, `release-buffer-early`, and `cancel` even when shop is `SUSPENDED` or `RESTRICTED` so customer deposits can always be refunded.
  - `DELETE /v1/shops/{shopId}/products/{productId}` (soft-archive `archived_at = now`, `is_published = false`, excluded from `product_limit`).

- [ ] **Step 1: Implement `SubscriptionExpirationJob` (hourly)**
  - Transition `shop_subscriptions` where `status IN ('TRIALING', 'ACTIVE') AND ends_at < now` → `GRACE_PERIOD`.
  - Transition `shop_subscriptions` where `status = 'GRACE_PERIOD' AND ends_at < now - interval '7 days'` → `RESTRICTED`.
  - Notify shop `OWNER` via `IN_APP` + outbox email when transitioning to `GRACE_PERIOD` or `RESTRICTED`.
- [ ] **Step 2: Wire subscription & suspended guards cleanly**
  - Apply `requireActiveSubscriptionForCreate` on new walk-in rental, new POS sale, create product, invite staff.
  - Block storefront checkouts when subscription is `RESTRICTED` or `CANCELLED` (in `DefaultShopDirectory`).
  - Allow `SUSPENDED` shops to read dashboard data and complete `return-and-settle` / deposit refunds; keep existing customer `/v1/me/...` orders showing real `shopName`/`shopSlug` even if shop was later suspended.
  - Fix `ShopStaffService.enforceStaffLimitForNewActiveMember` (`line 435`): change `> 0` to `>= 0`.
  - Add `DELETE /v1/shops/{shopId}/products/{productId}` (`MANAGER+`), rejecting if variant has active `PENDING_PAYMENT`/`CONFIRMED`/`IN_PROGRESS` orders, else setting `archived_at = now` and `is_published = false`; update `product_limit` count query to `WHERE archived_at IS NULL`.
- [ ] **Step 3: Run integration tests**
  Run: `cd backend && ./mvnw test -Dtest=Part3OpsRbacFinanceIntegrationTest,ArchitectureTest`
  Expected: PASS.

---

### Task 3: Backend — Financial RBAC Hardening, Auth Rate-Limiting & Platform Admin Fixes

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalBookingService.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/ShopSettingsService.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/AuthService.java` & `AuthController.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/PlatformUserService.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/PlatformShopService.java` & `UpdateShopStatusRequest.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/application/service/PlatformReportingService.java`

**Interfaces:**
- Modifies: `UpdateShopStatusRequest(String status, @NotBlank String reason)`.

- [ ] **Step 1: Tighten Financial RBAC**
  - `RentalBookingService.returnAndSettleOrder`: if `lateFee < suggestedLateFee` (waiving suggested late fee), require `ShopRoleCode.MANAGER` and write an `audit_logs` record (`RENTAL_WAIVE_LATE_FEE`).
  - `RentalBookingService.cancelOrder`: if order status is `CONFIRMED` (advance paid), require `ShopRoleCode.MANAGER` (matching `SaleOrderService.cancelOrder` on `PAID` sales).
  - `ShopSettingsService.updateSettings`: if `bankAccountInfo` changed compared to stored value, require `ShopRoleCode.OWNER` (`403 OWNER_REQUIRED`) and write an `audit_logs` record (`SHOP_UPDATE_BANK_ACCOUNT`).
- [ ] **Step 2: Harden Auth Rate-Limiting & Platform Admin**
  - `AuthService.requestPasswordReset`: enforce 60s per-email cooldown (`429 PASSWORD_RESET_TOO_FAST`) + IP rate-limit (`10/10m`); add IP brute-force rate limit (`20/10m`) on `login` and `register`.
  - `PlatformUserService`: merge `@Value("${app.security.bootstrap-admin.email:}")` into `platformAdminEmails` set (matching `AuthService` & `DefaultTenantGuard`).
  - `PlatformShopService.updateShopStatus`: accept & persist `reason` in `audit_logs`.
  - `PlatformReportingService.retryOutboxEvent`: reset `attempts = 0` alongside `status = 'PENDING'`.
  - `PlatformReportingService.getAuditLogs`: include `beforeData` and `afterData` JSON strings in response DTO.
- [ ] **Step 3: Run tests**
  Run: `cd backend && ./mvnw test -Dtest=Part3OpsRbacFinanceIntegrationTest,PlatformAdminExpansionIntegrationTest`
  Expected: PASS.

---

### Task 4: Backend — Operations, Fitting, CRM, N+1 Fix & Complete Transactional Emails

**Files:**
- Create: `backend/src/main/java/com/dipxinh/shared/util/HtmlEscapeUtils.java`
- Create: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalOverdueReminderJob.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalBookingService.java` & `ShopRentalOrderController.java`
- Modify: `backend/src/main/java/com/dipxinh/operations/internal/application/service/FittingService.java` & `ShopFittingController.java`
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/application/service/SaleOrderService.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/ShopStaffService.java`

**Interfaces:**
- Produces:
  - `POST /v1/shops/{shopId}/rental-orders/{orderId}/reject-transfer` (`{ reason }`) — cancels/rejects fake transfer proof and emails customer.
  - `PUT /v1/shops/{shopId}/customers/{customerId}` (`{ contactName, contactPhone, contactEmail?, measurements?, crmNotes?, riskFlag? }`).
  - `POST /v1/shops/{shopId}/fitting-appointments` (staff create) & `PATCH /v1/shops/{shopId}/fitting-appointments/{id}/reschedule`.
  - `GET /v1/shops/{shopId}/rental-orders` & `/sale-orders` support optional `customerId`, `page`, `size` filters + batch unit assignment loading (eliminating N+1).

- [ ] **Step 1: Add `HtmlEscapeUtils`, missing emails & `RentalOverdueReminderJob`**
  - Escape all untrusted strings (`customerName`, `shopName`, `reason`) in email templates across `SaleOrderService`, `RentalBookingService`, `FittingService`, `ShopStaffService`.
  - Enqueue customer emails on: rental/sale cancellation (including refund/forfeit notice), sale delivery completion, fitting cancellation, and reject-transfer.
  - Create `RentalOverdueReminderJob` (`@Scheduled(fixedDelay = 1_800_000L)`): find `IN_PROGRESS` orders where `return_due_at < now - graceMinutes` and `overdue_notified_at IS NULL`, enqueue reminder email + shop `IN_APP` notification, and stamp `overdue_notified_at = now`.
- [ ] **Step 2: Add Staff Fitting creation/reschedule, garment conflict warning, CRM update & N+1 batching**
  - Add `createShopFitting` and `rescheduleFitting` on `FittingService` / `ShopFittingController` (`STAFF+`).
  - When listing or creating fittings, compute `hasAvailabilityConflict` per requested variant (checking if available rental/sale stock on that date is `0`) and return as a non-blocking warning field.
  - Add `updateCustomerProfile` (`STAFF+`) exposing `measurements`, `crmNotes`, `riskFlag`, plus `customerId` filter on rental/sale/fitting list endpoints.
  - Batch-load `rental_order_unit_assignments` by `orderIds` in `RentalBookingService.mapOrdersWithRelations` (1 query instead of 2N queries).
- [ ] **Step 3: Run full Backend tests**
  Run: `cd backend && ./mvnw test`
  Expected: PASS.

---

### Task 5: Frontend — Multi-Shop Role Fix, Operations/CRM/Fitting UI & Platform Audit UI

**Files:**
- Modify: `frontend/src/app/layouts/ShopDashboardLayout.tsx` & `app/layouts/components/QuickLookupDialog.tsx`
- Modify: `frontend/src/features/dashboard/orders/RentalOrderDetailDrawer.tsx`, `SaleOrdersTab.tsx`, `OrdersPage.tsx`
- Modify: `frontend/src/features/dashboard/inventory/RentalUnitsDrawer.tsx`, `InventoryPage.tsx`
- Modify: `frontend/src/features/dashboard/schedule/FittingCalendarTab.tsx`, `SchedulePage.tsx`
- Modify: `frontend/src/features/dashboard/customers-staff/CustomersStaffPage.tsx`
- Modify: `frontend/src/features/platform/PlatformTenantsPage.tsx`, `PlatformSystemPage.tsx`

- [ ] **Step 1: Fix Multi-Shop Role Desync, Suspended Banner, Bell Polling & QuickLookup**
  - `ShopDashboardLayout.tsx`: resolve `currentRole` from the matched `:shopSlug` shop (`user?.platformAdmin ? 'PLATFORM_ADMIN' : mapShopRoleCode(shop.roleCode)`) and call `switchShop(shop.slug)` if out of sync; redirect to `/dashboard/select-shop` if `:shopSlug` is not in `mappedShops`; show clear `SUSPENDED`/`RESTRICTED` operational banner; poll notifications every `45s`.
  - `QuickLookupDialog.tsx`: hide Finance shortcut when `currentRole === 'SHOP_STAFF'`; add `salesApi.listOrders` search so `DXS-...` orders are searchable.
- [ ] **Step 2: Upgrade Orders, Inventory, Fitting & CRM UIs**
  - `RentalOrderDetailDrawer.tsx`: add `OUT_OF_SERVICE` & per-unit notes on return; add `extraChargeMethod` selector when `customerMustPayExtra > 0`; expose `refundAdvance` & `refundMethod` to `MANAGER+` on cancel; add `"Từ chối chứng từ"` on `AWAITING_VERIFICATION`; show `settlementNote`, `cancelReason`, `handedOverAt`, `returnedAt`.
  - `SaleOrdersTab.tsx` & `OrdersPage.tsx`: add `ConfirmDialog` + `refundMethod` selector when cancelling `PAID`/`COMPLETED` sales; add `EXPIRED` chip in `OrdersPage`.
  - `RentalUnitsDrawer.tsx` & `InventoryPage.tsx`: add `ConfirmDialog` before retiring a physical unit; add Archive product button (`DELETE /products/{id}`); show movement log in Rental Stock tab too.
  - `FittingCalendarTab.tsx` & `SchedulePage.tsx`: add `"Tạo lịch thử"` drawer & `"Đổi giờ"` modal; display garment conflict warning badge; pass all tried variants to `WalkInPosDrawer`.
  - `CustomersStaffPage.tsx`: honor `?customer=` URL param; hide `MANAGER` disable/revoke actions when `currentRole === 'SHOP_MANAGER'`; upgrade Customer Drawer with 3 tabs (Đơn Thuê / Đơn Mua / Lịch Thử filtered by `customerId`) + editable `measurements`, `crmNotes`, `riskFlag`.
  - `PlatformTenantsPage.tsx` & `PlatformSystemPage.tsx`: pass `reason` from `AuditConfirmDialog` to `updateShopStatus`; show expandable `beforeData`/`afterData` JSON in Audit Logs table.
- [ ] **Step 3: Run FE typecheck & production build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS with 0 errors.

---

### Task 6: Final End-to-End Verification & Memory Update

**Files:**
- Test: `backend/src/test/java/com/dipxinh/Part3OpsRbacFinanceIntegrationTest.java`
- Modify: `.agents/memory/PROJECT_STATE.md` (at implementation completion time)

- [ ] **Step 1: Run full Backend test suite**
  Run: `cd backend && ./mvnw test`
  Expected: All suites PASS (`FlywayMigrationTest` V1–V18, `ArchitectureTest`, `DipXinhCriticalInvariantsTest`, `DashboardReportingIntegrationTest`, `RentalUnitTrackingIntegrationTest`, `PlatformAdminExpansionIntegrationTest`, `Part1/Part2/Part3` integration tests).
- [ ] **Step 2: Run Frontend typecheck & production build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS with 0 errors.
- [ ] **Step 3: Update `.agents/memory/PROJECT_STATE.md`**
  Log Part 3 completion, updated business rules, and final pilot readiness checklist.
