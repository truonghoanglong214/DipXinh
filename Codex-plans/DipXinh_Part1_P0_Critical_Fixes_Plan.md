# DipXinh Part 1 — P0 Critical Fixes, Money Sync & Onboarding Repair Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Eliminate all 5 P0 runtime/operational blockers, money discrepancies, and broken onboarding funnels found in the full-project audit before opening pilot traffic — without introducing any new Flyway migrations.

**Architecture:** All fixes stay strictly inside existing Spring Modulith module boundaries (`identity`, `inventory`, `booking`, `sales`, `notification`) and React 5-layer FE architecture (`app / domains / features / shared`). No changes to `V1–V16`. Physical unit `CLEANING → READY` transitions use a dual guarantee: a lightweight `@Scheduled` job (`RentalUnitCleaningReleaseJob`) plus lazy reconciliation inside `RentalUnitService` and `RentalAvailabilityService` so units are never stuck at handover even between scheduler ticks.

**Tech Stack:** Java 21, Spring Boot (Spring Modulith), Spring Data JPA / `JdbcTemplate`, PostgreSQL 17, JUnit 5 + Testcontainers, React 19, TypeScript, Vite 8, Tailwind CSS v4, Docker Compose.

**Spec:** Full project audit report (`2026-12-17`) & user-approved 3-part remediation split ("Làm từng phần riêng ra — Phần 1: Vá khẩn cấp P0 & Lệch tiền").

---

## Global Constraints

- **Database immutability:** Do NOT modify `V1–V16` and do NOT add new Flyway migrations in Part 1.
- **Spring Modulith & Hexagonal boundaries:** Keep exactly **10** application modules in `ArchitectureTest`. No `..internal.domain..` dependency on Spring/JPA/Web; no `..internal.web..` dependency on `..internal.infrastructure..`.
- **Idempotency & Concurrency:** Preserve existing `FOR UPDATE` lock ordering and idempotency keys on rental handover/return and POS sales.
- **Frontend Production Discipline:** Zero demo fallback or `devtools/` code. Follow `docs/frontend/DESIGN_SYSTEM.md` ("Modern Atelier Precision"). Copy must match real backend Trial limits (`30 ngày · 5 nhân sự · 50 sản phẩm`, zero legacy "QR" copy).

## Review Focus

1. **Handed-Over Unit Query Under Active Assignments:** Calling `GET /v1/shops/{shopId}/rental-units` and `GET /v1/shops/{shopId}/rental-units/schedule` while at least 1 order is `IN_PROGRESS` MUST return `200 OK` with populated `activeOrderPublicCode` and `activeCustomerName` (no PostgreSQL 500 error).
2. **Post-Cleaning Handover Continuity:** When a returned unit's `actual_ready_at <= now` (even if the scheduled job has not ticked yet), both `listUnits(condition=READY)` and `handoverOrder` MUST treat and transition that unit to `READY` so handover succeeds instead of throwing `409 INSUFFICIENT_READY_UNITS`.
3. **Old-Order Early Release Isolation:** Calling `POST /v1/shops/{shopId}/rental-orders/{oldOrderId}/release-buffer-early` after the same physical unit was subsequently rented and returned on `newOrderId` (now `CLEANING`) MUST NOT prematurely flip the unit to `READY`.
4. **POS Cash Drawer vs DB Parity:** Creating a POS sale with `pickupMethod = LOCAL_DELIVERY` on `PosSaleDrawer` MUST display `subtotal + shippingFee` (respecting `freeShippingThreshold`) matching `SaleOrderService.createPosSale().totalAmount`, AND MUST NOT send a "30-minute transfer hold" email to returning customers.
5. **New Merchant & Invited Staff Redirect Preservation:** Registering via `/register?redirect=/invitations/accept?token=...` or `/register?intent=shop` MUST preserve context across email verification and login, and a 0-shop user landing on `/account/orders` MUST have a clear path to `/dashboard/select-shop` (create shop).

---

## File Structure Overview

### Backend (`backend/src/main/`)
- **Modify:** `java/com/dipxinh/inventory/internal/application/service/RentalUnitService.java` — Fix `ro.customer_profile_id` → `ro.customer_id`; add lazy `releaseExpiredCleaningUnits(shopId, now)`; sync `rental_orders.block_end_at` when `markReadyFromCleaning` completes all units of an order; replace hardcoded `24h` buffer with `shop.postReturnBufferHours()`; fix `getUnitSchedule` expired cleaning fallback.
- **Create:** `java/com/dipxinh/inventory/internal/application/service/RentalUnitCleaningReleaseJob.java` — `@Scheduled(fixedDelay = 60_000L)` batch job transitioning `CLEANING` units with `actual_ready_at <= now` back to `READY`.
- **Modify:** `java/com/dipxinh/inventory/internal/application/service/RentalAvailabilityService.java` — Call lazy cleaning release before `assignUnitsForHandover`; guard `releaseOrderUnitsFromCleaning(shopId, orderId)` to only flip units whose *latest* assignment is `orderId`.
- **Modify:** `java/com/dipxinh/inventory/internal/application/service/InventoryService.java` — Replace hardcoded `24` buffer hours (`line 157`) with `shop.postReturnBufferHours()`.
- **Modify:** `java/com/dipxinh/booking/internal/application/service/RentalBookingService.java` — On `returnAndSettleOrder`, if every returned unit has `returnCondition == READY` (or `postReturnBufferHours == 0`), set `blockEndAt = now` and `bufferReleasedAt = now`; guard `releaseBufferEarly` against already-released orders (`bufferReleasedAt != null`).
- **Modify:** `java/com/dipxinh/sales/internal/application/service/SaleOrderService.java` — Replace copy-paste 30m hold email in `createPosSale` (`lines 253-259`) with a clean POS payment confirmation receipt email (using `escapeHtml`); update sale notification `targetPath` (`lines 165, 307`) to `/dashboard/{slug}/orders?tab=sales`.
- **Modify:** `java/com/dipxinh/identity/internal/application/service/AuthService.java` & `AuthController.java` & `RegisterRequest.java` — Support optional sanitized `redirect` param in register/resend verification so verification email preserves `/verify-email?token=...&redirect=...`; align `RegisterRequest` password `@Size(min = 8, max = 100)`.
- **Test:** `backend/src/test/java/com/dipxinh/Part1CriticalFixesIntegrationTest.java` — Testcontainers suite covering all 5 Review Focus items.

### Frontend (`frontend/src/`)
- **Modify:** `features/dashboard/orders/PosSaleDrawer.tsx` — Preview & compute `shippingFee` (using `shop.shippingFee` and `shop.freeShippingThreshold`) when `LOCAL_DELIVERY` is selected so displayed total equals BE `paidAmount`.
- **Modify:** `features/storefront/cart-sales/SaleCartDrawer.tsx` & `app/layouts/StorefrontLayout.tsx` — Remove `freeShippingThreshold = 1000000` default fallback; hide freeship banner when threshold is `null`/`undefined`.
- **Modify:** `features/storefront/checkout/RentCheckoutPage.tsx` — Fix `freeShippingThreshold === 0` check (`!= null && rentalTotal >= shop.freeShippingThreshold`).
- **Modify:** `features/dashboard/orders/RentalOrderDetailDrawer.tsx` — Replace hardcoded `24h` / `60p` copy with dynamic shop settings or neutral copy; update return submit CTA text when `customerMustPayExtra > 0`.
- **Modify:** `features/dashboard/schedule/RentalStockCalendarTab.tsx` — Fix `PENDING_PAYMENT` filter to keep `AWAITING_VERIFICATION` orders visible past `holdExpiresAt`; use shop `postReturnBufferHours` instead of hardcoded `24`.
- **Modify:** `features/dashboard/orders/OrdersPage.tsx` — Sync `tab=sales` and `action=pos-sale` when URL search params change (so bell notification deep-links open the Sales tab).
- **Modify:** `features/auth/pages/RegisterPage.tsx`, `VerifyEmailPage.tsx`, `LoginPage.tsx`, `features/storefront/customer-orders/CustomerOrdersPage.tsx`, `features/dashboard/customers-staff/CustomersStaffPage.tsx`, `CreateShopDialog.tsx`, `ShopSelectorPage.tsx`, `app/layouts/AppHeader.tsx` — Preserve sanitized `?redirect=` across Register → VerifyEmail → Login; fix 0-shop owner onboarding redirect/CTA; distinguish `EMAIL_NOT_VERIFIED` from locked-account `403` on `LoginPage`; show full clickable invite link in `CustomersStaffPage`; unify Trial copy to `30 ngày · 5 nhân sự · 50 sản phẩm` (remove `"50 mã QR"` / `"14 ngày"`).

### Infra (`infra/docker/`)
- **Modify:** `infra/docker/compose.prod.yaml` & `infra/docker/.env.prod.example` — Rename `MAIL_REQUIRE_VERIFICATION` → `AUTH_REQUIRE_EMAIL_VERIFICATION` to match `application.yaml:74`.

---

## Tasks

### Task 1: Backend — Fix SQL 500 Crash in `RentalUnitService.loadActiveOrderBriefs`

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/RentalUnitService.java:546-571`
- Test: `backend/src/test/java/com/dipxinh/Part1CriticalFixesIntegrationTest.java`

**Interfaces:**
- Preserves existing `GET /v1/shops/{shopId}/rental-units` and `GET /v1/shops/{shopId}/rental-units/schedule` contracts, returning populated `activeOrderPublicCode` and `activeCustomerName`.

- [ ] **Step 1: Write failing integration test `listUnitsAndSchedule_succeedsWhenOrderIsHandedOver`**
  In `Part1CriticalFixesIntegrationTest.java`, create a shop + rental product + unit, create a walk-in order, hand it over (`IN_PROGRESS`), then call `GET /v1/shops/{shopId}/rental-units` and `GET /v1/shops/{shopId}/rental-units/schedule` and assert HTTP `200`, `physicalCondition == "OUT"`, and non-blank `activeOrderPublicCode` & `activeCustomerName`.
- [ ] **Step 2: Run test to verify failure**
  Run: `cd backend && ./mvnw test -Dtest=Part1CriticalFixesIntegrationTest#listUnitsAndSchedule_succeedsWhenOrderIsHandedOver`
  Expected: FAIL with PostgreSQL `column ro.customer_profile_id does not exist`.
- [ ] **Step 3: Fix JOIN column in `RentalUnitService.java:556`**
  Change `ON cp.shop_id = ro.shop_id AND cp.id = ro.customer_profile_id` to `ON cp.shop_id = ro.shop_id AND cp.id = ro.customer_id`.
- [ ] **Step 4: Re-run test to verify pass**
  Run: `cd backend && ./mvnw test -Dtest=Part1CriticalFixesIntegrationTest#listUnitsAndSchedule_succeedsWhenOrderIsHandedOver`
  Expected: PASS.

---

### Task 2: Backend — Auto-Release `CLEANING → READY`, Bidirectional `block_end_at` Sync & Dynamic Buffer Hours

**Files:**
- Create: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/RentalUnitCleaningReleaseJob.java`
- Modify: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/RentalUnitService.java:100-185, 330-350, 505-525`
- Modify: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/RentalAvailabilityService.java:375-430, 500-525`
- Modify: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/InventoryService.java:150-165`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalBookingService.java:450-525`
- Test: `backend/src/test/java/com/dipxinh/Part1CriticalFixesIntegrationTest.java`

**Interfaces:**
- Produces: `RentalUnitService.releaseExpiredCleaningUnits(UUID shopId, Instant now)` (package/service helper) and `RentalUnitCleaningReleaseJob.releaseExpiredCleaningUnits()` (`@Scheduled(fixedDelay = 60_000L)`).
- Modifies behavior of `POST .../return-and-settle`, `POST .../release-buffer-early`, `POST .../rental-units/{unitId}/mark-ready`, and `POST .../handover`.

- [ ] **Step 1: Write failing integration tests**
  In `Part1CriticalFixesIntegrationTest.java`, add:
  1. `expiredCleaningUnit_autoTransitionsToReadyAndAllowsNextHandover` — return Order 1 (`CLEANING`), backdate `rental_units.actual_ready_at` to `now - 1h`, call `handoverOrder` on Order 2 without running scheduler → assert `200` and unit assigned `OUT`.
  2. `returnAllUnitsReady_releasesOrderBlockEndAtImmediately` — return Order 1 with `returnCondition = READY` for all units → assert `order.blockEndAt <= now` and Storefront availability immediately restores capacity.
  3. `markReadyFromCleaning_releasesOrderBlockEndAtWhenAllOrderUnitsReady` — return Order 1 (`CLEANING`), call `POST .../rental-units/{unitId}/mark-ready` → assert `rental_orders.block_end_at <= now` and Storefront availability restores immediately.
  4. `releaseBufferEarlyOnOldOrder_doesNotFlipUnitCleaningFromNewerOrder` — Unit U assigned to Order A (returned `READY`) then assigned to Order B (returned `CLEANING`) → calling `release-buffer-early` on Order A returns `400`/`409` or leaves Unit U in `CLEANING`.
- [ ] **Step 2: Run tests to verify failure**
  Run: `cd backend && ./mvnw test -Dtest=Part1CriticalFixesIntegrationTest`
  Expected: FAIL on all 4 new assertions.
- [ ] **Step 3: Implement lazy + scheduled `CLEANING → READY` release & buffer sync**
  - Add `int releaseExpiredCleaningUnits(UUID shopId, Instant now)` (and global batch variant for `RentalUnitCleaningReleaseJob`) updating `rental_units SET physical_condition = 'READY', actual_ready_at = NULL WHERE physical_condition = 'CLEANING' AND is_retired = false AND actual_ready_at IS NOT NULL AND actual_ready_at <= :now`.
  - Invoke lazy release at start of `RentalUnitService.listUnits`, `RentalUnitService.getUnitSchedule`, and `RentalAvailabilityService.assignUnitsForHandover`.
  - In `RentalUnitService.getUnitSchedule`: only render a `CLEANING` block if `actualReadyAt != null && actualReadyAt.isAfter(now)` (remove the broken `+24h` fallback).
  - In `RentalUnitService.markReadyFromCleaning`: after marking unit `READY`, look up the unit's latest released `rental_order_unit_assignments.order_id`; if no other unit from that order is still in `CLEANING`, update `rental_orders SET block_end_at = LEAST(block_end_at, :now), buffer_released_at = COALESCE(buffer_released_at, :now) WHERE shop_id = :shopId AND id = :orderId AND status = 'COMPLETED'`.
  - In `RentalBookingService.returnAndSettleOrder`: inspect returned unit outcomes — if all units have `READY` (or `bufferHours == 0`), set `blockEndAt = now` and `bufferReleasedAt = now`; otherwise `blockEndAt = now + bufferHours`.
  - In `RentalBookingService.releaseBufferEarly`: if `order.getBufferReleasedAt() != null`, return current response idempotently without touching `rental_units`.
  - In `RentalAvailabilityService.releaseOrderUnitsFromCleaning(shopId, orderId)`: only flip a unit from `CLEANING` to `READY` if `orderId` is the unit's latest assignment (`ORDER BY assigned_at DESC LIMIT 1`).
  - Replace all 4 hardcoded `24` buffer hour literals in `InventoryService.java:157`, `RentalUnitService.java:165, 173, 512` with `shopDirectory.findOperationalInfoByShopId(shopId)`'s `postReturnBufferHours()`.
- [ ] **Step 4: Run tests & `ArchitectureTest`**
  Run: `cd backend && ./mvnw test -Dtest=Part1CriticalFixesIntegrationTest,ArchitectureTest`
  Expected: PASS.

---

### Task 3: Backend + Frontend — Fix POS Wrong Hold Email, POS Shipping Cash Discrepancy & Freeship Fallback

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/application/service/SaleOrderService.java:160-178, 250-262, 300-315`
- Modify: `frontend/src/features/dashboard/orders/PosSaleDrawer.tsx:100-140, 360-405`
- Modify: `frontend/src/features/storefront/cart-sales/SaleCartDrawer.tsx:20-50, 75-100`
- Modify: `frontend/src/app/layouts/StorefrontLayout.tsx:340-355`
- Modify: `frontend/src/features/storefront/checkout/RentCheckoutPage.tsx:92-105`
- Test: `backend/src/test/java/com/dipxinh/Part1CriticalFixesIntegrationTest.java`

**Interfaces:**
- Consumes: `shop.shippingFee` and `shop.freeShippingThreshold` (already in `Shop` context).
- Produces: POS email event `SALE_POS_RECEIPT` (or updated subject/body confirming paid receipt, NEVER "giữ hàng 30 phút").

- [ ] **Step 1: Write failing backend test `posSale_doesNotSend30MinuteHoldEmail`**
  In `Part1CriticalFixesIntegrationTest.java`, create a returning customer with `contactEmail`, run `POST /v1/shops/{shopId}/sale-orders/pos`, inspect `outbox_events` for that order → assert payload does NOT contain `"30 phút"` or `"Giữ hàng"`, and confirms `"Đã thanh toán"`. Also assert in-app notification `targetPath` for storefront sale includes `?tab=sales`.
- [ ] **Step 2: Fix `SaleOrderService.java`**
  - In `createPosSale()` (`lines 253-259`): change subject to `"[<shopName>] Xác nhận hóa đơn mua hàng #<publicCode>"` and body to confirm paid amount & payment method (escape `customer.contactName()` with HTML escaping).
  - In `checkoutStorefrontSale` (`line 165`) and `reportTransfer` (`line 307`): update `targetPath` to `"/dashboard/" + shop.slug() + "/orders?tab=sales"`.
- [ ] **Step 3: Fix `PosSaleDrawer.tsx`, `SaleCartDrawer.tsx`, `StorefrontLayout.tsx`, `RentCheckoutPage.tsx`**
  - `PosSaleDrawer.tsx`: compute `shippingFee = pickupMethod === 'LOCAL_DELIVERY' ? (shop.freeShippingThreshold != null && subtotal >= shop.freeShippingThreshold ? 0 : (shop.shippingFee ?? 0)) : 0` and `grandTotal = subtotal + shippingFee`; display breakdown (Tạm tính, Phí giao hàng, Tổng thu ngay) and submit button `Chốt Đơn Bán ({formatVnd(grandTotal)})`.
  - `SaleCartDrawer.tsx`: remove `= 1000000` default prop (`freeShippingThreshold?: number | null`); render freeship progress/banner **only** when `freeShippingThreshold != null && freeShippingThreshold > 0` (or immediate freeship badge if `=== 0`).
  - `RentCheckoutPage.tsx:99`: change `shop.freeShippingThreshold && ...` to `shop.freeShippingThreshold != null && rentalTotal >= shop.freeShippingThreshold`.
- [ ] **Step 4: Run BE test & FE typecheck/build**
  Run: `cd backend && ./mvnw test -Dtest=Part1CriticalFixesIntegrationTest#posSale_doesNotSend30MinuteHoldEmail` and `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS with 0 errors.

---

### Task 4: Backend + Frontend — Repair New Shop Owner Onboarding, Staff Invitation Redirect & Trial Copy

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/dto/RegisterRequest.java:10-20`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/AuthService.java:132-270`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/AuthController.java:80-125`
- Modify: `frontend/src/domains/auth/auth.api.ts`
- Modify: `frontend/src/features/auth/pages/RegisterPage.tsx`
- Modify: `frontend/src/features/auth/pages/VerifyEmailPage.tsx`
- Modify: `frontend/src/features/auth/pages/LoginPage.tsx`
- Modify: `frontend/src/features/storefront/customer-orders/CustomerOrdersPage.tsx`
- Modify: `frontend/src/features/dashboard/customers-staff/CustomersStaffPage.tsx:495-520`
- Modify: `frontend/src/features/dashboard/customers-staff/CreateShopDialog.tsx`
- Modify: `frontend/src/features/dashboard/customers-staff/ShopSelectorPage.tsx`
- Modify: `frontend/src/app/layouts/AppHeader.tsx`

**Interfaces:**
- Produces: Optional `redirect` query/body field (strictly sanitized: must start with `/` and not `//`) preserved across `POST /v1/auth/register` → verification link `/verify-email?token=...&redirect=...` → `/login?redirect=...`.

- [ ] **Step 1: Add sanitized `redirect` passthrough in BE `RegisterRequest` / `AuthService`**
  - Fix `RegisterRequest.password` `@Size(min = 8, max = 100, message = "Mật khẩu phải từ 8 đến 100 ký tự.")`.
  - Add optional `String redirect` to `RegisterRequest` (sanitize: accept only internal paths matching `^/[^/].*`, max 256 chars; default `null`).
  - Append `&redirect=<urlEncoded>` to the verification URL in `AuthService` when non-null.
- [ ] **Step 2: Repair FE Register → VerifyEmail → Login → Onboarding funnel**
  - `RegisterPage.tsx`: read `redirect` and `intent` (`shop` vs `customer`) from `useSearchParams()`. Default `redirect` to `/dashboard/select-shop` when registering from marketing/B2B flow (unless an explicit `?redirect=...` was passed, e.g., from `AcceptInvitationPage` or Storefront). Pass `redirect` to `authApi.register(...)` AND preserve it on the `"Tới trang đăng nhập"` link (`/login?redirect=...`).
  - `VerifyEmailPage.tsx`: read `redirect` from `useSearchParams()` and carry it onto the `"Đăng nhập ngay"` link (`/login?redirect=...`).
  - `LoginPage.tsx`:
    - Sanitize `redirectUrl` (only allow internal paths starting with `/` and not `//`).
    - Forward `?redirect=...` onto the `"Đăng ký"` link so invitees/customers keep their return path.
    - Show `needsVerification` **only** when `err.error === 'EMAIL_NOT_VERIFIED'` (NOT generic `err.status === 403` which also fires for locked accounts).
  - `CustomerOrdersPage.tsx`: add a clean secondary button/banner in header/empty state *"Bạn là chủ cửa hàng? Mở cửa hàng DịpXinh →"* linking to `/dashboard/select-shop` so no 0-shop user is ever stranded.
  - `CustomersStaffPage.tsx:507`: display and copy the full clickable invitation URL `${window.location.origin}/invitations/accept?token=${lastInviteToken}` instead of raw token.
  - Unify Trial copy across `LoginPage`, `RegisterPage`, `ShopSelectorPage`, `CreateShopDialog`, `AppHeader` to **`30 ngày dùng thử · tối đa 5 nhân sự · 50 sản phẩm`** and remove all legacy `"mã QR"` strings.
- [ ] **Step 3: Run BE & FE build checks**
  Run: `cd backend && ./mvnw test -Dtest=Part1CriticalFixesIntegrationTest` and `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS.

---

### Task 5: Infra + Dashboard UX Fixes (`AUTH_REQUIRE_EMAIL_VERIFICATION`, Orders Tab Sync, Calendar Filter & Buffer Copy)

**Files:**
- Modify: `infra/docker/compose.prod.yaml:42-46`
- Modify: `infra/docker/.env.prod.example:26-31`
- Modify: `frontend/src/features/dashboard/orders/OrdersPage.tsx:40-96`
- Modify: `frontend/src/features/dashboard/schedule/RentalStockCalendarTab.tsx:98-160`
- Modify: `frontend/src/features/dashboard/orders/RentalOrderDetailDrawer.tsx:395-410, 680-740`

**Interfaces:**
- Preserves existing Docker Compose service topology; fixes env binding so `AUTH_REQUIRE_EMAIL_VERIFICATION` in `.env.prod` controls `app.mail.require-email-verification`.

- [ ] **Step 1: Fix Docker env variable name**
  In `compose.prod.yaml:44` and `.env.prod.example:29`, change `MAIL_REQUIRE_VERIFICATION` → `AUTH_REQUIRE_EMAIL_VERIFICATION`.
- [ ] **Step 2: Fix `OrdersPage.tsx`, `RentalStockCalendarTab.tsx`, `RentalOrderDetailDrawer.tsx`**
  - `OrdersPage.tsx`: watch `searchParams` changes in `useEffect` to switch `activeTab` when `?tab=sales` or open POS drawer when `?action=pos-sale`.
  - `RentalStockCalendarTab.tsx`: keep `PENDING_PAYMENT` orders where `holdStage === 'AWAITING_VERIFICATION'` visible regardless of `holdExpiresAt`; use shop `postReturnBufferHours` (fallback `24`) instead of hardcoded `24`.
  - `RentalOrderDetailDrawer.tsx`: replace hardcoded `"24h"` / `"60p"` labels with dynamic values (`shop.postReturnBufferHours` / `shop.lateReturnGraceMinutes` or `"theo cấu hình shop"`); switch return CTA label to **"Xác nhận thu bù & Đóng đơn"** when `customerMustPayExtra > 0`.
- [ ] **Step 3: Validate Docker Compose & FE build**
  Run: `docker compose --env-file infra/docker/.env.prod.example -f infra/docker/compose.prod.yaml config -q` and `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: Exit code `0` for both.

---

### Task 6: Full Regression Verification & Memory Update

**Files:**
- Test: `backend/src/test/java/com/dipxinh/Part1CriticalFixesIntegrationTest.java`
- Modify: `.agents/memory/PROJECT_STATE.md` (at implementation completion time)

- [ ] **Step 1: Run full Backend test suite**
  Run: `cd backend && ./mvnw test`
  Expected: All existing tests (19) + `Part1CriticalFixesIntegrationTest` PASS (`0` failures).
- [ ] **Step 2: Run Frontend typecheck & production build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS with `0` TypeScript errors and clean Vite bundle.
- [ ] **Step 3: Update `.agents/memory/PROJECT_STATE.md`**
  Log Part 1 completion, files changed, and verified test counts.
