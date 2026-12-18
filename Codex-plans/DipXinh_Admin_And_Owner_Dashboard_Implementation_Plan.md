# DipXinh Platform Admin & Shop Owner Financial Dashboard Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Build two enterprise-grade analytics and financial management dashboards (both Backend APIs and Frontend UI) exclusively on DipXinh's existing Lean MVP data (`V1–V14`): (1) a **Platform Admin Console** for cross-tenant GMV, growth, quota monitoring, plan management, and outbox/audit health, and (2) a **Shop Owner Financial Dashboard** separating Revenue vs. Cashflow vs. Security Deposit Escrow, with payment-method reconciliation, top products, and an exportable Cashflow Ledger.

**Architecture:** All read-only cross-domain SQL aggregations live inside the existing Spring Modulith `com.dipxinh.reporting` module using `JdbcTemplate` (preserving the exact 10-module boundary verified by `ArchitectureTest`), while tenant plan mutations live in `com.dipxinh.identity`. On the Frontend, we keep Zero Extra Dependencies by adding lightweight, responsive, accessible SVG chart primitives in `frontend/src/shared/ui/charts/` styled with Modern Atelier Precision tokens, consumed via `frontend/src/domains/reporting/`.

**Tech Stack:** Java 21, Spring Boot (Spring Modulith), Spring Data JDBC (`JdbcTemplate`), PostgreSQL 17, Flyway (`V15`), JUnit 5 + Testcontainers, React 19, TypeScript, Vite 8, Tailwind CSS v4, GSAP (`@gsap/react`), `lucide-react`.

**Spec:** Agreed in conversation on 2026-12-14 — exploit existing database tables (`rental_orders`, `rental_order_items`, `sale_orders`, `sale_order_items`, `payment_transactions`, `deposit_accounts`, `deposit_movements`, `shops`, `shop_subscriptions`, `saas_plans`, `outbox_events`, `audit_logs`) without introducing new business domains (no shop expense tracking, no SaaS billing/invoicing engine).

---

## Global Constraints

- **Database immutability:** Never modify `V1–V14`. Only add forward migration `V15__dashboard_analytics_indexes.sql` (indexes only, zero new business tables).
- **Spring Modulith & Hexagonal boundaries:** Keep exactly **10** application modules in `ArchitectureTest`. No `..internal.domain..` dependency on Spring/JPA/Web, and no `..internal.web..` dependency on `..internal.infrastructure..`.
- **Tenant & PII isolation:**
  - Shop Owner endpoints require `ShopRoleCode.MANAGER` (which permits `OWNER` and `MANAGER`, blocks `STAFF` with `403`).
  - Platform Admin endpoints require `tenantGuard.requirePlatformAdmin(actorUserId)` and MUST NOT leak customer PII (names, phones, addresses) from tenant orders.
- **Zero Extra Dependencies (FE):** Do NOT add chart packages to `frontend/package.json`. Build custom responsive SVG charts in `frontend/src/shared/ui/charts/`.
- **Design System & Bundle:** Follow `docs/frontend/DESIGN_SYSTEM.md` ("Modern Atelier Precision", `font-mono tabular-nums` for currency/KPIs, no `font-serif` in dashboards, `prefers-reduced-motion` safe GSAP). Main JS chunk must stay `< 500 kB`.
- **CSV Export Security:** All exported CSV cells must neutralize Excel formula injection (prefix leading `=`, `+`, `-`, `@` with `'`) and prepend UTF-8 BOM (`\uFEFF`) for Vietnamese text in Excel.

## Review Focus

1. **Deposit vs. Revenue Confusion:** Security deposits (`SECURITY_DEPOSIT` collection and `DEP_REFUND_TX` refund) MUST appear in `cashIn`/`cashOut` and `heldDeposits`, NEVER in `rentalRevenue` or `totalRevenue`.
2. **Timezone-Accurate Bucketing:** Daily/weekly/monthly time-series buckets MUST convert UTC `timestamptz` into the shop's `timeZone` (or `Asia/Ho_Chi_Minh` for Platform Admin) via `AT TIME ZONE`, preventing late-night Vietnamese orders (`22:00 UTC+7`) from spilling into the next day.
3. **Division-by-Zero & Empty Period Deltas:** When the previous comparison period has `0` revenue/orders, `deltaPercent` MUST return `null` (displayed as `Mới` or `—` on FE) instead of `Infinity`/`NaN`/`ArithmeticException`.
4. **Invalid or Oversized Date Ranges:** Requests with `from > to` or span `> 366 days` MUST return `400 INVALID_DATE_RANGE` cleanly instead of scanning unbounded history.
5. **Cross-Tenant & Role Isolation:** A `STAFF` user calling `/reports/analytics` or `/reports/cashflow-ledger`, a Shop Owner calling `/v1/platform/**`, or a Manager querying another shop's `shopId` MUST receive `403`.

---

## File Structure Overview

### Backend (`backend/src/main/`)
- **Create:** `resources/db/migration/V15__dashboard_analytics_indexes.sql` — Covering indexes for fast date-range reporting & outbox queries.
- **Create:** `java/com/dipxinh/reporting/internal/web/PlatformReportingController.java` — Platform overview, single-shop analytics, outbox list/retry, audit logs.
- **Create:** `java/com/dipxinh/reporting/internal/application/service/PlatformReportingService.java` — Platform SQL aggregations & outbox retry logic.
- **Create:** `java/com/dipxinh/reporting/internal/web/dto/PlatformOverviewResponse.java` — DTOs for platform KPIs, time-series, plan mix, top shops, quota alerts.
- **Create:** `java/com/dipxinh/reporting/internal/web/dto/PlatformShopAnalyticsResponse.java` — Single-shop non-PII analytics DTO.
- **Create:** `java/com/dipxinh/reporting/internal/web/dto/PlatformSystemDtos.java` — `OutboxEventItem`, `OutboxSummaryResponse`, `AuditLogItem`.
- **Modify:** `java/com/dipxinh/identity/internal/web/PlatformShopController.java` — Add `GET /v1/platform/plans` and `POST /v1/platform/shops/{shopId}/plan`.
- **Modify:** `java/com/dipxinh/identity/internal/application/service/PlatformShopService.java` — Implement `listPlans()` and `updateShopPlan()` + write `audit_logs`.
- **Create:** `java/com/dipxinh/identity/internal/web/dto/PlatformPlanResponse.java` & `UpdateShopPlanRequest.java`.
- **Create:** `java/com/dipxinh/reporting/internal/web/dto/ShopAnalyticsResponse.java` — Shop KPIs with `%` delta, time-series, breakdowns (method/channel/source), top products, deposit risk orders.
- **Create:** `java/com/dipxinh/reporting/internal/web/dto/CashflowLedgerResponse.java` — Paginated unified cashflow ledger DTO.
- **Create:** `java/com/dipxinh/reporting/internal/application/service/ShopCashflowLedgerService.java` — Unified ledger query (`payment_transactions` + `sale_orders`) & safe UTF-8 BOM CSV builder.
- **Modify:** `java/com/dipxinh/reporting/internal/application/service/ShopReportingService.java` — Add `getAnalytics(shopId, actorUserId, from, to, granularity)`.
- **Modify:** `java/com/dipxinh/reporting/internal/web/ShopReportingController.java` — Add `/analytics`, `/cashflow-ledger`, `/cashflow-ledger/export`.
- **Test:** `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java` (update to V15) & `backend/src/test/java/com/dipxinh/DashboardReportingIntegrationTest.java` (new Testcontainers suite).

### Frontend (`frontend/src/`)
- **Create:** `shared/ui/charts/KpiTrendCard.tsx`, `DateRangePresets.tsx`, `StackedBarChart.tsx`, `DonutChart.tsx`, `QuotaBar.tsx`, `index.ts`.
- **Modify:** `domains/reporting/reporting.types.ts` & `domains/reporting/reporting.api.ts`.
- **Create:** `features/dashboard/finance/CashflowLedgerSection.tsx` & `features/dashboard/finance/DepositRiskPanel.tsx`.
- **Modify:** `features/dashboard/finance/FinancePage.tsx` — Full 3-tier Shop Owner Financial Dashboard.
- **Create:** `features/platform/PlatformTenantDetailDrawer.tsx` & `features/platform/PlatformSystemPage.tsx`.
- **Modify:** `features/platform/PlatformOverviewPage.tsx`, `features/platform/PlatformTenantsPage.tsx`.
- **Modify:** `app/layouts/PlatformAdminLayout.tsx` & `app/router/platform.routes.tsx` — Add `Hệ thống & Nhật ký` (`/platform/system`) route & nav item.

---

## Tasks

### Task 1: Forward Migration `V15` — Analytics & Outbox Indexes

**Files:**
- Create: `backend/src/main/resources/db/migration/V15__dashboard_analytics_indexes.sql`
- Modify: `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`

**Interfaces:**
- Produces: PostgreSQL indexes speeding up date-range aggregations on `payment_transactions`, `rental_orders`, `sale_orders`, `outbox_events`, and `audit_logs`.

- [ ] **Step 1: Update `FlywayMigrationTest` to assert migration `V15` is applied**
  In `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`, update the expected applied migration count/latest version check from `14` to `15`.

- [ ] **Step 2: Create `V15__dashboard_analytics_indexes.sql`**
  Add idempotent `CREATE INDEX IF NOT EXISTS` statements:
  - `ix_payment_tx_shop_status_created ON payment_transactions(shop_id, status, created_at DESC)`
  - `ix_rental_orders_shop_settled_at ON rental_orders(shop_id, settled_at DESC) WHERE settled_at IS NOT NULL`
  - `ix_rental_orders_created_at ON rental_orders(created_at DESC)`
  - `ix_sale_orders_shop_paid_at ON sale_orders(shop_id, paid_at DESC) WHERE paid_at IS NOT NULL`
  - `ix_outbox_events_created_at ON outbox_events(created_at DESC)`
  - `ix_audit_logs_created_at ON audit_logs(created_at DESC)`

- [ ] **Step 3: Run Flyway migration test**
  Run: `cd backend && ./mvnw test -Dtest=FlywayMigrationTest`
  Expected: `Tests run: 1, Failures: 0, Errors: 0`

- [ ] **Step 4: Commit**
  `git add backend/src/main/resources/db/migration/V15__dashboard_analytics_indexes.sql backend/src/test/java/com/dipxinh/FlywayMigrationTest.java && git commit -m "chore(db): add V15 analytics and outbox indexes"`

---

### Task 2: Backend Platform Admin Analytics & System Health APIs

**Files:**
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/web/dto/PlatformOverviewResponse.java`
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/web/dto/PlatformShopAnalyticsResponse.java`
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/web/dto/PlatformSystemDtos.java`
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/application/service/PlatformReportingService.java`
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/web/PlatformReportingController.java`

**Interfaces:**
- Consumes: `TenantGuard.requirePlatformAdmin(UUID)`, `JdbcTemplate`, `Clock`.
- Produces:
  - `GET /v1/platform/reports/overview?from=YYYY-MM-DD&to=YYYY-MM-DD&granularity=DAY|WEEK|MONTH` → `PlatformOverviewResponse`
  - `GET /v1/platform/reports/shops/{shopId}?from=YYYY-MM-DD&to=YYYY-MM-DD` → `PlatformShopAnalyticsResponse`
  - `GET /v1/platform/system/outbox?status=ALL|PENDING|FAILED|PUBLISHED&limit=50` → `PlatformSystemDtos.OutboxSummaryResponse`
  - `POST /v1/platform/system/outbox/{eventId}/retry` → `204 No Content`
  - `GET /v1/platform/system/audit-logs?limit=50` → `List<PlatformSystemDtos.AuditLogItem>`

- [ ] **Step 1: Define DTO records**
  - `PlatformOverviewResponse`:
    - `fromDate`, `toDate`, `granularity`, `timeZone` (`Asia/Ho_Chi_Minh`)
    - `KpiBlock`: `totalGmv`, `gmvDeltaPercent` (nullable `BigDecimal`), `rentalGmv`, `saleGmv`, `totalOrders`, `ordersDeltaPercent`, `rentalOrders`, `saleOrders`, `totalShops`, `activeShops`, `trialShops`, `suspendedShops`, `newShopsInPeriod`, `newShopsDeltaPercent`, `heldDepositsTotal`, `outboxPendingCount`, `outboxFailedCount`
    - `List<TimeSeriesPoint>` (`bucket`, `rentalGmv`, `saleGmv`, `ordersCount`, `newShopsCount`)
    - `List<PlanDistributionItem>` (`planCode`, `planName`, `shopCount`)
    - `List<TopShopItem>` (`shopId`, `slug`, `name`, `status`, `planCode`, `gmv`, `ordersCount`) — top 8 in period
    - `List<QuotaAlertItem>` (`shopId`, `slug`, `name`, `planCode`, `productUsed`, `productLimit`, `productUsagePercent`, `staffUsed`, `staffLimit`, `staffUsagePercent`) — shops where product or staff usage `>= 80%`
  - `PlatformShopAnalyticsResponse`: `shopId`, `slug`, `name`, `status`, `planCode`, `ownerEmail`, `ownerDisplayName`, `createdAt`, `productUsed`, `productLimit`, `staffUsed`, `staffLimit`, `rentalGmv`, `saleGmv`, `totalGmv`, `rentalOrdersCount`, `saleOrdersCount`, `heldDeposits`, `activeCustomersCount`.
  - `PlatformSystemDtos`: `OutboxSummaryResponse(long pendingCount, long processingCount, long publishedCount, long failedCount, List<OutboxEventItem> items)`, `OutboxEventItem(UUID id, UUID shopId, String eventType, String status, int attempts, Instant createdAt, Instant nextAttemptAt, Instant publishedAt)`, `AuditLogItem(UUID id, UUID shopId, String shopName, UUID actorUserId, String actorEmail, String action, String entityType, UUID entityId, Instant createdAt)`.

- [ ] **Step 2: Implement `PlatformReportingService`**
  - Validate date range (`from <= to`, max 366 days; default last 30 days). Compute previous period of equal length `[from - days, from - 1]` for `%` delta; return `null` delta when previous is `0`.
  - Aggregate GMV across all shops using `AT TIME ZONE 'Asia/Ho_Chi_Minh'` + `date_trunc('day'|'week'|'month', ...)`. Exclude `SECURITY_DEPOSIT` from GMV (same formula as `ShopReportingService`).
  - `retryOutboxEvent(UUID eventId, UUID actorUserId)`: require platform admin, update `outbox_events SET status = 'PENDING', next_attempt_at = now() WHERE id = ? AND status = 'FAILED'`; throw `ResourceNotFoundException` if not found or `BusinessRuleException("OUTBOX_NOT_FAILED", ...)` if not failed.
  - Ensure zero customer PII fields are ever selected or returned.

- [ ] **Step 3: Implement `PlatformReportingController`**
  Wire the 5 endpoints under `/v1/platform`, extracting `principal.userId()` from `@AuthenticationPrincipal AuthenticatedUser` (or `UserPrincipal` matching `PlatformShopController`).

- [ ] **Step 4: Compile & verify architecture rules**
  Run: `cd backend && ./mvnw test -Dtest=ArchitectureTest`
  Expected: `Tests run: 2, Failures: 0, Errors: 0` (still exactly 10 modules).

- [ ] **Step 5: Commit**
  `git add backend/src/main/java/com/dipxinh/reporting && git commit -m "feat(reporting): add platform admin overview, tenant analytics and system health APIs"`

---

### Task 3: Backend Platform SaaS Plan Management & Audit Logging

**Files:**
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/PlatformPlanResponse.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/UpdateShopPlanRequest.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/PlatformShopService.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/PlatformShopController.java`

**Interfaces:**
- Produces:
  - `GET /v1/platform/plans` → `List<PlatformPlanResponse>` (`id`, `code`, `name`, `staffLimit`, `productLimit`, `pricePerMonth`, `isActive`)
  - `POST /v1/platform/shops/{shopId}/plan` (`{ planCode, reason }`) → `PlatformShopResponse`

- [ ] **Step 1: Add DTOs `PlatformPlanResponse` and `UpdateShopPlanRequest`**
  `UpdateShopPlanRequest(@NotBlank String planCode, String reason)`.

- [ ] **Step 2: Extend `PlatformShopService`**
  - Add `listPlans(UUID actorUserId)` querying `saas_plans WHERE is_active = true ORDER BY price_per_month ASC`.
  - Add `updateShopPlan(UUID shopId, UUID actorUserId, String planCode, String reason)`:
    - Verify `requirePlatformAdmin`, validate shop exists, look up active `saas_plans` by `planCode` (throw `ResourceNotFoundException("PLAN_NOT_FOUND", ...)` if absent).
    - Update latest `shop_subscriptions` row for `shopId` (`SET plan_id = ?, status = CASE WHEN ? = 'TRIAL' THEN 'TRIALING' ELSE 'ACTIVE' END`) or insert one if missing.
    - Insert an `audit_logs` record (`action = 'PLATFORM_CHANGE_PLAN'`, `entity_type = 'SHOP'`, `entity_id = shopId`, metadata JSON with oldPlan/newPlan/reason).
  - Also write an `audit_logs` record inside existing `updateShopStatus(...)` (`action = 'PLATFORM_CHANGE_SHOP_STATUS'`).

- [ ] **Step 3: Expose endpoints on `PlatformShopController`**
  Add `@GetMapping("/plans")` (or move class mapping to `/v1/platform` with `/shops`, `/shops/{shopId}/status`, `/shops/{shopId}/plan`, `/plans` — preserving exact existing paths `/v1/platform/shops` and `/v1/platform/shops/{shopId}/status`).

- [ ] **Step 4: Compile & run ArchitectureTest**
  Run: `cd backend && ./mvnw test -Dtest=ArchitectureTest`
  Expected: PASS.

- [ ] **Step 5: Commit**
  `git add backend/src/main/java/com/dipxinh/identity && git commit -m "feat(identity): add platform SaaS plan switching and audit logging"`

---

### Task 4: Backend Shop Owner Financial Analytics API (`/reports/analytics`)

**Files:**
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/web/dto/ShopAnalyticsResponse.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/application/service/ShopReportingService.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/web/ShopReportingController.java`

**Interfaces:**
- Consumes: `TenantGuard.requireRole(shopId, actorUserId, ShopRoleCode.MANAGER)`, `ShopDirectory.findOperationalInfoByShopId(shopId)`.
- Produces: `GET /v1/shops/{shopId}/reports/analytics?from=YYYY-MM-DD&to=YYYY-MM-DD&granularity=DAY|WEEK|MONTH` → `ShopAnalyticsResponse`.

- [ ] **Step 1: Define `ShopAnalyticsResponse` DTO**
  - `shopId`, `fromDate`, `toDate`, `previousFromDate`, `previousToDate`, `granularity`, `timeZone`
  - `KpiSummary`:
    - `totalRevenue`, `totalRevenueDeltaPercent`
    - `rentalRevenue`, `rentalRevenueDeltaPercent`
    - `saleRevenue`, `saleRevenueDeltaPercent`
    - `cashIn`, `cashOut`, `netCashflow`, `netCashflowDeltaPercent`
    - `heldDeposits`, `heldDepositOrdersCount`, `depositsDueNext7Days`
    - `pendingReceivables` (remaining unpaid rental balance on `CONFIRMED` orders + reported pending transfers)
    - `totalOrdersCount`, `ordersDeltaPercent`, `averageOrderValue`
  - `List<TimeSeriesPoint>`: `bucket`, `rentalRevenue`, `saleRevenue`, `cashIn`, `cashOut`, `ordersCount`
  - `List<PaymentMethodBreakdown>`: `method` (`BANK_TRANSFER` | `CASH`), `cashIn`, `cashOut`, `netAmount`, `txCount`
  - `List<ChannelBreakdown>`: `channel` (`STOREFRONT` | `IN_STORE_POS`), `revenue`, `ordersCount`
  - `RevenueSourceBreakdown`: `rentalBase`, `lateFee`, `damageFee`, `sale`
  - `List<TopProductItem>`: `productId`, `productTitle`, `category` (`RENTAL` | `SALE`), `revenue`, `quantity`, `ordersCount` (top 5 rental + top 5 sale)
  - `List<DepositRiskOrderItem>`: `orderId`, `publicCode`, `customerName`, `customerPhone`, `returnDueAt`, `depositHeld`, `isOverdue` (up to 10 `IN_PROGRESS` orders sorted overdue-first)

- [ ] **Step 2: Implement `getAnalytics(...)` in `ShopReportingService`**
  - Validate `from <= to` and span `<= 366` days; default to current month (`1st → today`).
  - Calculate **Cashflow (`cashIn` / `cashOut`)** strictly from `payment_transactions` (`status = 'VERIFIED'`) + `sale_orders` (`status IN ('PAID', 'COMPLETED')`). Remember: `SECURITY_DEPOSIT` is included in `cashIn`, `DEP_REFUND_TX` in `cashOut`, but NEITHER is in `rentalRevenue`!
  - Compute `byPaymentMethod` across both `payment_transactions.method` and `sale_orders.payment_method` so shop owners can match their exact bank account vs. physical cash register.
  - Compute `depositsDueNext7Days` for `rental_orders WHERE status = 'IN_PROGRESS' AND return_due_at < now + 7 days`.
  - Compute `topProducts` from `rental_order_items` (orders in `CONFIRMED/IN_PROGRESS/COMPLETED`) and `sale_order_items` (orders in `PAID/COMPLETED`).

- [ ] **Step 3: Add `@GetMapping("/analytics")` to `ShopReportingController`**

- [ ] **Step 4: Compile & run ArchitectureTest**
  Run: `cd backend && ./mvnw test -Dtest=ArchitectureTest`
  Expected: PASS.

- [ ] **Step 5: Commit**
  `git add backend/src/main/java/com/dipxinh/reporting && git commit -m "feat(reporting): add shop owner financial analytics endpoint"`

---

### Task 5: Backend Shop Cashflow Ledger & Safe CSV Export APIs

**Files:**
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/web/dto/CashflowLedgerResponse.java`
- Create: `backend/src/main/java/com/dipxinh/reporting/internal/application/service/ShopCashflowLedgerService.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/web/ShopReportingController.java`

**Interfaces:**
- Produces:
  - `GET /v1/shops/{shopId}/reports/cashflow-ledger?from=&to=&type=ALL|COLLECTION|REFUND|SALE&method=ALL|CASH|BANK_TRANSFER&q=&page=0&size=25` → `CashflowLedgerResponse`
  - `GET /v1/shops/{shopId}/reports/cashflow-ledger/export?from=&to=&type=&method=&q=` → `ResponseEntity<byte[]>` (`Content-Type: text/csv; charset=UTF-8`, `Content-Disposition: attachment; filename="so-quy-<from>-<to>.csv"`)

- [ ] **Step 1: Define `CashflowLedgerResponse` DTO**
  - `fromDate`, `toDate`, `page`, `size`, `totalElements`, `totalPages`
  - `BigDecimal totalIn`, `BigDecimal totalOut`, `BigDecimal netAmount`
  - `List<LedgerEntry>`: `id`, `occurredAt`, `orderType` (`RENTAL` | `SALE`), `orderId`, `orderCode`, `customerName`, `direction` (`IN` | `OUT`), `category` (`ADVANCE` | `RENTAL_BALANCE` | `SECURITY_DEPOSIT` | `EXTRA_CHARGE` | `DEPOSIT_REFUND` | `ADVANCE_REFUND` | `SALE_PAYMENT`), `method` (`CASH` | `BANK_TRANSFER`), `amount`, `externalReference`.

- [ ] **Step 2: Implement `ShopCashflowLedgerService`**
  - Require `ShopRoleCode.MANAGER`. Validate date range (`<= 366` days).
  - Build a unified `UNION ALL` SQL CTE combining:
    1. `payment_transactions` (joined with `rental_orders` & `customer_profiles`), deriving `category` from `idempotency_key` suffix (`:ADVANCE`, `:RENTAL_BALANCE`, `:SECURITY_DEPOSIT`, `:EXTRA_CHARGE`, `:DEP_REFUND_TX`, `:ADVANCE_REFUND`) and `direction` (`COLLECTION` → `IN`, `REFUND` → `OUT`).
    2. `sale_orders` (`status IN ('PAID', 'COMPLETED')`, joined with `customer_profiles`), mapped as `orderType = 'SALE'`, `direction = 'IN'`, `category = 'SALE_PAYMENT'`, `occurredAt = paid_at`, `amount = paid_amount`.
  - Apply optional filters (`type`, `method`, case-insensitive `q` matching `orderCode` or `customerName`). Return aggregate totals (`totalIn`, `totalOut`, `netAmount`) + paginated rows (`LIMIT ? OFFSET ?`).
  - Implement `exportCsv(...)` capped at 5,000 rows, prepending UTF-8 BOM `\uFEFF`, Vietnamese headers (`Thời gian,Mã đơn,Loại đơn,Khách hàng,Hạng mục,Chiều tiền,Phương thức,Số tiền (VND),Mã tham chiếu`), and neutralizing formula-injection prefixes (`=`, `+`, `-`, `@`).

- [ ] **Step 3: Wire `/cashflow-ledger` and `/cashflow-ledger/export` in `ShopReportingController`**

- [ ] **Step 4: Write Integration Test `DashboardReportingIntegrationTest`**
  Create `backend/src/test/java/com/dipxinh/DashboardReportingIntegrationTest.java` (`@SpringBootTest` + PostgreSQL 17 Testcontainers) pinning all 5 Review Focus cases:
  1. Rental advance + handover (`rental_balance` + `security_deposit`) + return settlement (`late_fee`, `deposit_refunded`) + Sale order → verify `ShopAnalyticsResponse` excludes security deposit from `rentalRevenue`, includes it in `cashIn`/`cashOut`, and splits `BANK_TRANSFER` vs `CASH` accurately.
  2. Empty previous period returns `null` delta (never throws).
  3. Invalid date range (`from > to` and `> 366 days`) returns `400 INVALID_DATE_RANGE`.
  4. `STAFF` calling `/reports/analytics` or `/cashflow-ledger`, and Shop Owner calling `/v1/platform/reports/overview` return `403`.
  5. Cashflow ledger CSV export starts with UTF-8 BOM and escapes a customer name beginning with `=CMD()`.
  6. Platform overview returns aggregated GMV, plan mix, quota alerts, and `POST /v1/platform/shops/{shopId}/plan` updates subscription + writes `audit_logs`.

- [ ] **Step 5: Run full backend test suite**
  Run: `cd backend && ./mvnw test`
  Expected: All tests pass (0 failures, 0 errors).

- [ ] **Step 6: Commit**
  `git add backend/ && git commit -m "feat(reporting): add shop cashflow ledger, safe CSV export, and integration tests"`

---

### Task 6: Frontend Shared Chart & KPI Primitives (Zero Extra Dependencies)

**Files:**
- Create: `frontend/src/shared/ui/charts/KpiTrendCard.tsx`
- Create: `frontend/src/shared/ui/charts/DateRangePresets.tsx`
- Create: `frontend/src/shared/ui/charts/StackedBarChart.tsx`
- Create: `frontend/src/shared/ui/charts/DonutChart.tsx`
- Create: `frontend/src/shared/ui/charts/QuotaBar.tsx`
- Create: `frontend/src/shared/ui/charts/index.ts`

**Interfaces:**
- Produces reusable components for both Shop Owner Finance and Platform Admin dashboards:
  - `KpiTrendCard({ label, value, subtext, deltaPercent, icon, tone })` — shows `font-mono tabular-nums` value + green/red pill badge (`+12.4%` / `-5.1%` / `Mới` when `deltaPercent === null`).
  - `DateRangePresets({ from, to, granularity, onChange })` — quick buttons (`Hôm nay`, `7 ngày`, `30 ngày`, `Tháng này`) + native date inputs + optional `Ngày / Tuần / Tháng` segmented control.
  - `StackedBarChart({ data, series, formatValue, height })` — responsive SVG stacked bar chart with Y-axis compact VND ticks (`0`, `5tr`, `10tr`), X-axis date labels, interactive hover tooltip, legend, and empty state.
  - `DonutChart({ segments, centerLabel, centerValue, formatValue })` — SVG stroke-dasharray donut ring + right-side breakdown legend with percentage bars.
  - `QuotaBar({ label, used, limit })` — progress bar turning amber at `>= 80%` and danger red at `>= 95%`.

- [ ] **Step 1: Build the 5 chart/KPI components in `frontend/src/shared/ui/charts/`**
  Follow `docs/frontend/DESIGN_SYSTEM.md`: crisp borders (`border-border-default`), Atelier palette (`--color-primary`, `--color-status-info`, `--color-status-success`, `--color-status-warning`), `font-mono tabular-nums`, keyboard/hover accessible tooltips, no `font-serif`.

- [ ] **Step 2: Export from `frontend/src/shared/ui/charts/index.ts`**

- [ ] **Step 3: Verify TypeScript & Vite build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: 0 errors.

- [ ] **Step 4: Commit**
  `git add frontend/src/shared/ui/charts && git commit -m "feat(ui): add zero-dependency Atelier SVG chart and KPI trend primitives"`

---

### Task 7: Frontend Reporting Domain Types & API Client

**Files:**
- Modify: `frontend/src/domains/reporting/reporting.types.ts`
- Modify: `frontend/src/domains/reporting/reporting.api.ts`

**Interfaces:**
- Produces strongly typed DTOs & methods on `reportingApi`:
  - `getShopAnalytics(shopId, { from, to, granularity })`
  - `getCashflowLedger(shopId, { from, to, type, method, q, page, size })`
  - `downloadCashflowLedgerCsv(shopId, { from, to, type, method, q })` (uses `fetch` with credentials/auth header to trigger browser `.csv` download cleanly)
  - `getPlatformOverview({ from, to, granularity })`
  - `getPlatformShopAnalytics(shopId, { from, to })`
  - `listPlatformPlans()`
  - `updatePlatformShopPlan(shopId, planCode, reason?)`
  - `getPlatformOutbox({ status, limit })`
  - `retryPlatformOutboxEvent(eventId)`
  - `getPlatformAuditLogs(limit?)`

- [ ] **Step 1: Update `reporting.types.ts` with exact 1-1 types matching Backend Tasks 2–5**
- [ ] **Step 2: Add all methods to `reporting.api.ts`**
- [ ] **Step 3: Verify TypeScript compiles**
  Run: `npm --prefix frontend run typecheck`
  Expected: 0 errors.
- [ ] **Step 4: Commit**
  `git add frontend/src/domains/reporting && git commit -m "feat(reporting-fe): add platform and shop financial analytics API contracts"`

---

### Task 8: Frontend Shop Owner Financial Dashboard (`FinancePage` Upgrade)

**Files:**
- Create: `frontend/src/features/dashboard/finance/DepositRiskPanel.tsx`
- Modify: `frontend/src/features/dashboard/finance/FinancePage.tsx`

**Interfaces:**
- Consumes: `reportingApi.getShopAnalytics`, `KpiTrendCard`, `DateRangePresets`, `StackedBarChart`, `DonutChart`, `MoneySummaryList`.
- Produces: Full 3-tier Shop Owner Financial Command Center at `/dashboard/:slug/finance` (with Tabs: `Tổng quan nguồn tiền` | `Sổ quỹ & Đối soát` — Tab 2 wired in Task 9).

- [ ] **Step 1: Create `DepositRiskPanel.tsx`**
  Displays `depositRiskOrders` (active `IN_PROGRESS` orders holding customer deposits), highlighting overdue returns with a danger badge, `returnDueAt`, `depositHeld`, and direct link to `/dashboard/:slug/orders?orderId=...`.

- [ ] **Step 2: Redesign `FinancePage.tsx`**
  - Top bar: `PageHeader` + `DateRangePresets` (`Hôm nay / 7 ngày / 30 ngày / Tháng này` + granularity `Ngày / Tuần / Tháng`).
  - **Tier 1 (4 KPI Cards with `%` trend vs previous period):**
    1. `Doanh thu thuần` (`totalRevenue` + delta `%`)
    2. `Thực thu ròng (Cashflow)` (`netCashflow` + subtext `Thu X · Chi Y`)
    3. `Quỹ cọc thế chân đang giữ` (`heldDeposits` + warning subtext `Dự kiến hoàn 7 ngày tới: ...`)
    4. `Công nợ & Đơn chờ duyệt` (`pendingReceivables` + AOV subtext)
  - **Tier 2 (Visual Analytics Grid):**
    - Left (8 cols): `StackedBarChart` toggling between `Doanh thu (Thuê vs Bán)` and `Dòng tiền (Tiền vào vs Tiền ra)`.
    - Right (4 cols): **Đối soát nguồn tiền (Két & Ngân hàng)** card showing `BANK_TRANSFER` vs `CASH` (Thu / Chi / Ròng) + `DonutChart` for Channel (`Online` vs `POS`) and Revenue Source (`Thuê gốc / Phí trễ / Hư hỏng / Bán lẻ`).
  - **Tier 3 (Operational Money & Merchandising):**
    - Left (6 cols): `DepositRiskPanel` (đơn đang giữ cọc & quá hạn trả).
    - Right (6 cols): **Top sản phẩm sinh lời** (tab `Cho thuê` / `Bán lẻ` with revenue & order count).
  - Subtle GSAP stagger entrance on KPI cards using `useGSAP` with `prefers-reduced-motion` guard.

- [ ] **Step 3: Verify typecheck & build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: 0 errors.

- [ ] **Step 4: Commit**
  `git add frontend/src/features/dashboard/finance && git commit -m "feat(finance-fe): upgrade shop owner financial dashboard with cashflow and charts"`

---

### Task 9: Frontend Shop Cashflow Ledger & CSV Export (`CashflowLedgerSection`)

**Files:**
- Create: `frontend/src/features/dashboard/finance/CashflowLedgerSection.tsx`
- Modify: `frontend/src/features/dashboard/finance/FinancePage.tsx`

**Interfaces:**
- Consumes: `reportingApi.getCashflowLedger`, `reportingApi.downloadCashflowLedgerCsv`, `DataTable`, `FilterToolbar`.
- Produces: Interactive Cashflow Ledger tab inside `FinancePage.tsx`.

- [ ] **Step 1: Build `CashflowLedgerSection.tsx`**
  - Filter bar: Type (`Tất cả / Thu tiền thuê & cọc / Hoàn cọc & hủy / Bán hàng`), Payment Method (`Tất cả / Chuyển khoản / Tiền mặt`), Search (`Mã đơn hoặc tên khách`), and `Xuất CSV đối soát` button (with loading spinner + toast).
  - Summary strip: `Tổng thu (+)` (emerald), `Tổng chi (-)` (rose), `Ròng kỳ này` (primary).
  - Responsive `DataTable` showing Time, Order Code (link to order), Customer, Category badge (`Cọc 30%`, `Thu 70%`, `Thế chân`, `Hoàn cọc`, `Bán hàng`...), Method badge, signed `font-mono` Amount, External Reference, plus Previous/Next pagination.

- [ ] **Step 2: Mount `CashflowLedgerSection` as the second tab (`Sổ quỹ & Đối soát`) in `FinancePage.tsx`**
  Sync date range (`fromDate`, `toDate`) automatically with the top `DateRangePresets`.

- [ ] **Step 3: Verify typecheck & build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: 0 errors.

- [ ] **Step 4: Commit**
  `git add frontend/src/features/dashboard/finance && git commit -m "feat(finance-fe): add filterable cashflow ledger and CSV export"`

---

### Task 10: Frontend Platform Admin Executive Dashboard (`PlatformOverviewPage`)

**Files:**
- Modify: `frontend/src/features/platform/PlatformOverviewPage.tsx`

**Interfaces:**
- Consumes: `reportingApi.getPlatformOverview`, `KpiTrendCard`, `DateRangePresets`, `StackedBarChart`, `DonutChart`, `QuotaBar`.
- Produces: Enterprise 3-tier Platform Admin Dashboard at `/platform`.

- [ ] **Step 1: Redesign `PlatformOverviewPage.tsx`**
  - Header + `DateRangePresets` (`7 ngày / 30 ngày / Tháng này / Tùy chọn` + `Ngày / Tuần / Tháng`).
  - **Tier 1 (4 Executive KPI Cards with `%` trend):**
    1. `Tổng GMV toàn sàn` (`totalGmv` + `%` delta + subtext `Thuê ... · Bán ...`)
    2. `Cửa hàng (Tenants)` (`activeShops` / `totalShops` + `+newShops` trong kỳ + badge `Trial` / `Suspended`)
    3. `Tổng đơn hàng toàn sàn` (`totalOrders` + `%` delta + `Thuê / Bán`)
    4. `Quỹ cọc lưu thông & Sức khỏe Email` (`heldDepositsTotal` + status badge `Outbox lỗi: N` linking to `/platform/system`)
  - **Tier 2 (Visual Analytics):**
    - Left (8 cols): `StackedBarChart` of Platform GMV (Rental vs Sale) over time.
    - Right (4 cols): `DonutChart` of SaaS Plan distribution (`TRIAL` vs `PRO`).
  - **Tier 3 (Leaderboards & Actionable Alerts):**
    - Left (7 cols): **Top cửa hàng doanh thu cao nhất** (`DataTable` with Shop, Plan, Orders, GMV, click to inspect).
    - Right (5 cols): **Cảnh báo sắp chạm hạn mức (`>= 80%`)** with `QuotaBar` for SP & NV + quick link to upgrade plan.

- [ ] **Step 2: Verify typecheck & build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: 0 errors.

- [ ] **Step 3: Commit**
  `git add frontend/src/features/platform/PlatformOverviewPage.tsx && git commit -m "feat(platform-fe): upgrade platform admin overview dashboard"`

---

### Task 11: Frontend Tenant Detail Drawer, Plan Upgrade & System Health Page

**Files:**
- Create: `frontend/src/features/platform/PlatformTenantDetailDrawer.tsx`
- Create: `frontend/src/features/platform/PlatformSystemPage.tsx`
- Modify: `frontend/src/features/platform/PlatformTenantsPage.tsx`
- Modify: `frontend/src/app/layouts/PlatformAdminLayout.tsx`
- Modify: `frontend/src/app/router/platform.routes.tsx`

**Interfaces:**
- Consumes: `reportingApi.getPlatformShopAnalytics`, `reportingApi.listPlatformPlans`, `reportingApi.updatePlatformShopPlan`, `reportingApi.getPlatformOutbox`, `reportingApi.retryPlatformOutboxEvent`, `reportingApi.getPlatformAuditLogs`, `Drawer`, `AuditConfirmDialog`.
- Produces:
  - Slide-over `PlatformTenantDetailDrawer` accessible from both `PlatformOverviewPage` and `PlatformTenantsPage` (view shop GMV, orders, held deposits, quota bars, switch SaaS Plan `TRIAL`/`PRO`, and toggle `ACTIVE`/`SUSPENDED`).
  - `/platform/system` route (`PlatformSystemPage`) with 2 tabs: `Hàng đợi Email (Outbox)` (KPI counts + filter + 1-click `Thử gửi lại` for `FAILED` events) and `Nhật ký Kiểm toán (Audit Logs)`.

- [ ] **Step 1: Build `PlatformTenantDetailDrawer.tsx`**
  Loads `getPlatformShopAnalytics` + `listPlatformPlans`, renders non-PII financial metrics, `QuotaBar`s, Plan selector + `AuditConfirmDialog` to confirm plan change or suspend/reactivate.

- [ ] **Step 2: Wire `PlatformTenantDetailDrawer` into `PlatformTenantsPage.tsx` & `PlatformOverviewPage.tsx`**
  Clicking a shop row or `Chi tiết` opens the drawer; successful plan/status mutation refreshes the parent list.

- [ ] **Step 3: Build `PlatformSystemPage.tsx` and wire `/platform/system`**
  Update `platform.routes.tsx` to lazy-load `PlatformSystemPage` on `/platform/system`, and add the `Hệ thống & Nhật ký` nav item in `PlatformAdminLayout.tsx`.

- [ ] **Step 4: Verify typecheck, build & chunk sizes**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: 0 errors, main chunk `< 500 kB`.

- [ ] **Step 5: Commit**
  `git add frontend/ && git commit -m "feat(platform-fe): add tenant detail drawer, plan switching, and system health page"`

---

### Task 12: End-to-End Verification & Project Memory Update

**Files:**
- Modify: `.agents/memory/PROJECT_STATE.md`

- [ ] **Step 1: Run full Backend test suite**
  Run: `cd backend && ./mvnw test`
  Expected: All tests pass (`ArchitectureTest`, `FlywayMigrationTest` V1–V15, `DipXinhCriticalInvariantsTest`, `DashboardReportingIntegrationTest`).

- [ ] **Step 2: Run full Frontend typecheck & production build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: 0 errors, 0 chunk warnings `> 500 kB`.

- [ ] **Step 3: Update `.agents/memory/PROJECT_STATE.md`**
  Log completion of Admin & Shop Owner Financial Dashboards (`V15`, new endpoints, new UI charts & pages) in `Progress Log`, `Current Focus`, and `Next Up`.

- [ ] **Step 4: Commit memory update**
  `git add .agents/memory/PROJECT_STATE.md && git commit -m "docs(memory): record completion of platform admin and shop financial dashboards"`
