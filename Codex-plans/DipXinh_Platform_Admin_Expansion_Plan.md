# DipXinh Platform Admin Expansion Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Expand DipXinh's Platform Admin Console from 3 basic monitoring screens into a practical, pilot-ready SaaS operations suite by adding 4 right-sized capabilities: (1) Platform User Management (manual email verify, lock/unlock, force logout-all), (2) SaaS Plans CRUD & Shop Subscription Extension, (3) Platform-to-Shop Broadcast Announcements, and (4) Live SMTP Test Email in System Health.

**Architecture:** No new Flyway migrations or database tables are required—all 4 features build directly on existing schema (`app_users`, `auth_sessions`, `saas_plans`, `shop_subscriptions`, `notifications`, `outbox_events`, `audit_logs`) while strictly preserving the 10-module Spring Modulith boundary (`ArchitectureTest`). User & Plan/Subscription mutations live in `com.dipxinh.identity`; Broadcast notifications live in `com.dipxinh.notification`; Test Email queueing lives in `com.dipxinh.reporting` + `EmailOutboxWorker`. On the Frontend, Platform Admin expands cleanly to 5 sidebar items (`/platform`, `/platform/shops`, `/platform/users`, `/platform/plans`, `/platform/system`) using existing `shared/ui` & `AuditConfirmDialog` patterns.

**Tech Stack:** Java 21, Spring Boot (Spring Modulith), Spring Data JDBC (`JdbcTemplate`) / JPA, PostgreSQL 17, JUnit 5 + Testcontainers, React 19, TypeScript, Vite 8, Tailwind CSS v4, `lucide-react`.

**Spec:** Agreed in conversation on 2026-12-16 — lean, pilot-focused expansion (explicitly excluding Impersonation, Feature Flags, Maintenance Mode, automated payment gateways, and infra CPU/disk monitoring).

---

## Global Constraints

- **Database immutability:** Do NOT modify `V1–V16`. Reuse existing tables (`app_users`, `auth_sessions`, `saas_plans`, `shop_subscriptions`, `notifications`, `outbox_events`, `audit_logs`).
- **Spring Modulith & Hexagonal boundaries:** Keep exactly **10** application modules in `ArchitectureTest`. No `..internal.domain..` dependency on Spring/JPA/Web, and no `..internal.web..` dependency on `..internal.infrastructure..`.
- **Platform Admin Security & Safety:**
  - Every `/v1/platform/**` endpoint MUST call `tenantGuard.requirePlatformAdmin(actorUserId)` (returns `403` for non-platform-admin users).
  - Platform Admin CANNOT lock/disable their own account (`400 CANNOT_MODIFY_SELF_STATUS`) and CANNOT lock/disable/revoke sessions of another `PLATFORM_ADMIN` account (`403 CANNOT_MODIFY_PLATFORM_ADMIN`).
  - Every mutating Platform Admin action MUST write an `audit_logs` record (`actor_user_id`, `action`, `target_type`, `target_id`, `details` jsonb, `occurred_at`).
- **Frontend Production & Design System:** Follow `docs/frontend/DESIGN_SYSTEM.md` ("Modern Atelier Precision", light palette, `AuditConfirmDialog` with typed reason for destructive/sensitive actions, zero `devtools/` or demo fallback code).

## Review Focus

1. **Self-Lockout & Peer-Admin Protection:** Attempting to lock/disable oneself or another `ROLE_PLATFORM_ADMIN` MUST fail with `400`/`403` and leave `app_users.status` unchanged.
2. **Force Logout-All Completeness:** Revoking all sessions for a user MUST set `revoked_at` on all active `auth_sessions` AND invalidate active `auth_refresh_tokens` so refresh token rotation fails with `401` immediately.
3. **Plan Code Uniqueness & Validation:** Creating a plan with a duplicate `code` MUST return `409 PLAN_CODE_EXISTS`; negative limits or prices MUST return `400`.
4. **Subscription Extension Consistency:** Extending a shop's subscription MUST ensure `ends_at > starts_at` and update `status` cleanly (e.g., `TRIALING` or `ACTIVE`), never leaving `ends_at` in the past when reactivating.
5. **Broadcast Target Isolation:** `SINGLE_SHOP` broadcast without `shopId` or targeting a non-existent `shopId` MUST return `400`/`404`; `ALL_ACTIVE_SHOPS` MUST NOT send to `SUSPENDED` shops.

---

## File Structure Overview

### Backend (`backend/src/main/`)
- **Create:** `java/com/dipxinh/identity/internal/web/PlatformUserController.java` — `GET /v1/platform/users`, `POST .../verify-email`, `POST .../status`, `POST .../logout-all`.
- **Create:** `java/com/dipxinh/identity/internal/application/service/PlatformUserService.java` — User search, manual email verification, status lock/unlock, session revocation + `audit_logs`.
- **Create:** `java/com/dipxinh/identity/internal/web/dto/PlatformUserDtos.java` — `PlatformUserResponse`, `UpdatePlatformUserStatusRequest`.
- **Modify:** `java/com/dipxinh/identity/internal/web/PlatformShopController.java` — Add `POST /v1/platform/plans`, `PUT /v1/platform/plans/{planId}`, `POST /v1/platform/shops/{shopId}/subscription/extend`.
- **Modify:** `java/com/dipxinh/identity/internal/application/service/PlatformShopService.java` — Add `createPlan`, `updatePlan`, `extendShopSubscription` + `audit_logs` + expose `subscriptionStatus`/`subscriptionEndsAt` in `PlatformShopSummary`.
- **Modify:** `java/com/dipxinh/identity/internal/web/dto/PlatformShopResponse.java` & `PlatformPlanResponse.java` (plus `CreatePlatformPlanRequest.java`, `UpdatePlatformPlanRequest.java`, `ExtendSubscriptionRequest.java`).
- **Modify:** `java/com/dipxinh/identity/internal/application/port/ShopProvisioningPort.java` & `JdbcShopProvisioningAdapter.java` — JDBC queries/updates for `saas_plans` CRUD and `shop_subscriptions` extension.
- **Create:** `java/com/dipxinh/notification/internal/web/PlatformBroadcastController.java` — `POST /v1/platform/notifications/broadcast`.
- **Create:** `java/com/dipxinh/notification/internal/application/service/PlatformBroadcastService.java` — Fan-out `IN_APP` notifications (`PLATFORM_ANNOUNCEMENT`) to target shop owners + `audit_logs`.
- **Modify:** `java/com/dipxinh/reporting/internal/web/PlatformReportingController.java` & `PlatformReportingService.java` — Add `POST /v1/platform/system/test-email`.
- **Modify:** `EmailOutboxWorker` (in `notification`/`identity` outbox handler) — Handle `PLATFORM_TEST_EMAIL` event type to send test email via `JavaMailSender`.
- **Test:** `backend/src/test/java/com/dipxinh/PlatformAdminExpansionIntegrationTest.java` — Testcontainers suite covering all 4 features + Review Focus edge cases.

### Frontend (`frontend/src/`)
- **Modify:** `domains/reporting/reporting.types.ts` & `domains/reporting/reporting.api.ts` (or `domains/platform/` API helpers) — Add types & API calls for Users, Plans CRUD, Subscription Extend, Broadcast, and Test Email.
- **Create:** `features/platform/PlatformUsersPage.tsx` — User directory, search/filter, manual verify, lock/unlock, logout-all.
- **Create:** `features/platform/PlatformPlansPage.tsx` — Plans table + Create/Edit Plan modal.
- **Modify:** `features/platform/PlatformTenantDetailDrawer.tsx` — Show current subscription status/expiry + "Gia hạn gói" form.
- **Modify:** `features/platform/PlatformSystemPage.tsx` — Add "Kiểm tra gửi Email (SMTP)" card + "Gửi Thông báo Sàn (Broadcast)" card/tab.
- **Modify:** `features/dashboard/` notification popover (`DashboardTopBar.tsx`) — Render `PLATFORM_ANNOUNCEMENT` payload cleanly.
- **Modify:** `app/layouts/PlatformAdminLayout.tsx` & `app/router/platform.routes.tsx` — Add `Người dùng` (`/platform/users`) and `Gói dịch vụ` (`/platform/plans`) navigation & routes.

---

## Tasks

### Task 1: Backend — Platform User Management (`PlatformUserController` & `PlatformUserService`)

**Files:**
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/PlatformUserDtos.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/application/service/PlatformUserService.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/PlatformUserController.java`
- Test: `backend/src/test/java/com/dipxinh/PlatformAdminExpansionIntegrationTest.java`

**Interfaces:**
- Produces:
  - `GET /v1/platform/users?query=&status=&limit=50` → `List<PlatformUserResponse>`
  - `POST /v1/platform/users/{userId}/verify-email` → `PlatformUserResponse`
  - `POST /v1/platform/users/{userId}/status` (`{ status: "ACTIVE"|"LOCKED"|"DISABLED", reason: string }`) → `PlatformUserResponse`
  - `POST /v1/platform/users/{userId}/logout-all` (`{ reason: string }`) → `204 No Content`

- [ ] **Step 1: Define DTOs in `PlatformUserDtos.java`**
  Include `PlatformUserResponse(UUID id, String email, String displayName, String status, boolean emailVerified, OffsetDateTime emailVerifiedAt, long ownedShopCount, long activeSessionCount, boolean isPlatformAdmin, OffsetDateTime createdAt)`, `UpdatePlatformUserStatusRequest(String status, String reason)`, and `PlatformLogoutAllRequest(String reason)`.
- [ ] **Step 2: Implement `PlatformUserService.java`**
  - Call `tenantGuard.requirePlatformAdmin(actorUserId)` at the start of every method.
  - Query `app_users` joined with `platform_admins` (exists check), `shops` (owner count), and `auth_sessions` (`revoked_at IS NULL AND absolute_expires_at > now()`).
  - `verifyEmailManually`: set `email_verified_at = now()` if null, record `audit_logs` (`PLATFORM_VERIFY_USER_EMAIL`).
  - `updateUserStatus`: reject self-modification (`400 CANNOT_MODIFY_SELF_STATUS`) and target `platform_admins` (`403 CANNOT_MODIFY_PLATFORM_ADMIN`); update `app_users.status`; if `LOCKED` or `DISABLED`, also revoke all active `auth_sessions` & `auth_refresh_tokens`; record `audit_logs` (`PLATFORM_CHANGE_USER_STATUS`).
  - `revokeAllUserSessions`: reject target `platform_admins` if not self; revoke `auth_sessions` (`revocation_reason = 'PLATFORM_ADMIN_REVOKE'`) & `auth_refresh_tokens`; record `audit_logs` (`PLATFORM_REVOKE_USER_SESSIONS`).
- [ ] **Step 3: Implement `PlatformUserController.java`**
  Wire the 4 endpoints under `/v1/platform/users` using `@AuthenticationPrincipal UserPrincipal principal`.
- [ ] **Step 4: Run `ArchitectureTest` & compile**
  Run: `cd backend && ./mvnw test -Dtest=ArchitectureTest`
  Expected: PASS (module boundaries preserved).

---

### Task 2: Backend — SaaS Plans CRUD & Shop Subscription Extension

**Files:**
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/CreatePlatformPlanRequest.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/UpdatePlatformPlanRequest.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/ExtendSubscriptionRequest.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/PlatformShopResponse.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/port/ShopProvisioningPort.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/persistence/JdbcShopProvisioningAdapter.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/PlatformShopService.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/PlatformShopController.java`

**Interfaces:**
- Produces:
  - `POST /v1/platform/plans` → `PlatformPlanResponse` (`201 Created`)
  - `PUT /v1/platform/plans/{planId}` → `PlatformPlanResponse` (`200 OK`)
  - `POST /v1/platform/shops/{shopId}/subscription/extend` → `PlatformShopResponse` (`200 OK`)
  - Extended `PlatformShopResponse` with `String subscriptionStatus` and `OffsetDateTime subscriptionEndsAt`.

- [ ] **Step 1: Add request DTOs & extend `PlatformShopResponse`**
  Validate `code` (`@NotBlank`, uppercase slug pattern), `name` (`@NotBlank`), `staffLimit >= 0`, `productLimit >= 0`, `pricePerMonth >= 0`.
  In `ExtendSubscriptionRequest`: `Integer addMonths` (1..36, optional), `OffsetDateTime newEndsAt` (optional), `String status` (optional `ACTIVE` | `TRIALING`), `@NotBlank String reason`.
- [ ] **Step 2: Extend `ShopProvisioningPort` & `JdbcShopProvisioningAdapter`**
  - Update `listAllShops` query to include latest `shop_subscriptions.status` and `shop_subscriptions.ends_at`.
  - Implement `insertPlan`, `updatePlan`, and `extendLatestSubscription(shopId, newEndsAt, newStatus)`.
  - Handle duplicate `saas_plans.code` cleanly (`409 PLAN_CODE_EXISTS`).
- [ ] **Step 3: Update `PlatformShopService` & `PlatformShopController`**
  - Enforce `tenantGuard.requirePlatformAdmin(actorUserId)`.
  - Compute `targetEndsAt`: if `newEndsAt != null` use it; else if `addMonths != null` take `max(currentEndsAt, now()).plusMonths(addMonths)`. Reject if `targetEndsAt <= starts_at` or `targetEndsAt <= now()` (`400 INVALID_SUBSCRIPTION_END_DATE`).
  - Write `audit_logs` (`PLATFORM_CREATE_PLAN`, `PLATFORM_UPDATE_PLAN`, `PLATFORM_EXTEND_SUBSCRIPTION`).
- [ ] **Step 4: Compile & run `ArchitectureTest`**
  Run: `cd backend && ./mvnw test -Dtest=ArchitectureTest`
  Expected: PASS.

---

### Task 3: Backend — Platform Broadcast Announcements & SMTP Test Email

**Files:**
- Create: `backend/src/main/java/com/dipxinh/notification/internal/web/PlatformBroadcastController.java`
- Create: `backend/src/main/java/com/dipxinh/notification/internal/application/service/PlatformBroadcastService.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/web/PlatformReportingController.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/application/service/PlatformReportingService.java`
- Modify: `EmailOutboxWorker` (locate exact file with `rg -l "EmailOutboxWorker" backend/src/`)

**Interfaces:**
- Produces:
  - `POST /v1/platform/notifications/broadcast` (`{ targetScope: "ALL_ACTIVE_SHOPS"|"SINGLE_SHOP", shopId?: UUID, title: string, message: string }`) → `{ recipientCount: int, shopCount: int }`
  - `POST /v1/platform/system/test-email` (`{ toEmail: string }`) → `{ outboxEventId: UUID, status: "PENDING" }`

- [ ] **Step 1: Implement `PlatformBroadcastService` & `PlatformBroadcastController`**
  - Call `tenantGuard.requirePlatformAdmin(actorUserId)`.
  - If `SINGLE_SHOP`, verify `shopId != null` and shop exists (`404` otherwise), and target active `OWNER`/`MANAGER` members of that shop.
  - If `ALL_ACTIVE_SHOPS`, query all active `OWNER` users of `ACTIVE` shops.
  - Insert `notifications` rows (`channel = 'IN_APP'`, `template_code = 'PLATFORM_ANNOUNCEMENT'`, `payload = {"title": ..., "message": ...}`, `status = 'SENT'`).
  - Record `audit_logs` (`PLATFORM_BROADCAST_NOTIFICATION`).
- [ ] **Step 2: Implement `POST /v1/platform/system/test-email` & Outbox Handler**
  - In `PlatformReportingService.sendTestEmail(actorUserId, toEmail)`: validate email format, insert `outbox_events` (`event_type = 'PLATFORM_TEST_EMAIL'`, `payload = {"toEmail": toEmail, "triggeredByUserId": actorUserId}`), record `audit_logs` (`PLATFORM_TEST_EMAIL`).
  - In `EmailOutboxWorker`: add handler branch for `PLATFORM_TEST_EMAIL` to send a plain/HTML test email via `JavaMailSender` with subject `"[DịpXinh] Kiểm tra cấu hình SMTP thành công"`.
- [ ] **Step 3: Write Integration Tests in `PlatformAdminExpansionIntegrationTest.java`**
  Cover: User verify/lock/self-lock/logout-all, Plan create/duplicate-code/update, Subscription extend, Broadcast `ALL_ACTIVE_SHOPS` vs `SINGLE_SHOP`, and Test Email queueing + non-admin `403`.
- [ ] **Step 4: Run full Backend test suite**
  Run: `cd backend && ./mvnw test`
  Expected: All existing tests + `PlatformAdminExpansionIntegrationTest` PASS.

---

### Task 4: Frontend — API Client, `PlatformUsersPage` & `PlatformPlansPage`

**Files:**
- Modify: `frontend/src/domains/reporting/reporting.types.ts` (or create `frontend/src/domains/platform/platform.types.ts` & `platform.api.ts` — keep consistent with `domains/reporting/reporting.api.ts` where platform calls currently live)
- Create: `frontend/src/features/platform/PlatformUsersPage.tsx`
- Create: `frontend/src/features/platform/PlatformPlansPage.tsx`
- Modify: `frontend/src/app/layouts/PlatformAdminLayout.tsx`
- Modify: `frontend/src/app/router/platform.routes.tsx`

- [ ] **Step 1: Add TypeScript types & API functions**
  Add `PlatformUserItem`, `PlatformBroadcastResult`, `CreatePlatformPlanInput`, `UpdatePlatformPlanInput`, `ExtendSubscriptionInput`, and update `PlatformShopItem` with `subscriptionStatus` & `subscriptionEndsAt`.
- [ ] **Step 2: Build `PlatformUsersPage.tsx`**
  - `PageHeader` + `FilterToolbar` (search email/tên + filter `Tất cả | ACTIVE | LOCKED | DISABLED`).
  - `DataTable` showing Email, Tên hiển thị, Trạng thái, Xác minh Email (`Đã xác minh` / `Chưa xác minh`), Số Shop sở hữu, Phiên đang mở, Thao tác (`Kích hoạt Email`, `Khóa`/`Mở khóa`, `Đăng xuất tất cả`) using `AuditConfirmDialog`.
- [ ] **Step 3: Build `PlatformPlansPage.tsx`**
  - `PageHeader` with `+ Tạo gói mới` button.
  - `DataTable` / Cards showing `code`, `name`, `staffLimit`, `productLimit`, `pricePerMonth`, `isActive`, and `Chỉnh sửa` button opening native `<Dialog>` form.
- [ ] **Step 4: Wire Navigation & Routes**
  - Add `Quản Lý Người Dùng` (`/platform/users`) and `Quản Lý Gói Dịch Vụ` (`/platform/plans`) to `PlatformAdminLayout.tsx`.
  - Replace `<Navigate to="/platform/shops" />` for `plans` in `platform.routes.tsx` with `PlatformPlansPage`, and add `<Route path="users" element={<PlatformUsersPage />} />`.
- [ ] **Step 5: Verify FE typecheck & build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS 0 errors.

---

### Task 5: Frontend — Subscription Extension, Broadcast & Test SMTP UI

**Files:**
- Modify: `frontend/src/features/platform/PlatformTenantDetailDrawer.tsx`
- Modify: `frontend/src/features/platform/PlatformTenantsPage.tsx`
- Modify: `frontend/src/features/platform/PlatformSystemPage.tsx`
- Modify: `frontend/src/app/layouts/DashboardTopBar.tsx` (notification rendering for `PLATFORM_ANNOUNCEMENT`)

- [ ] **Step 1: Add Subscription Expiry & Extension to `PlatformTenantDetailDrawer.tsx` & `PlatformTenantsPage.tsx`**
  - Display `subscriptionStatus` & `subscriptionEndsAt` badge on shop row/drawer.
  - Add quick buttons (`+1 tháng`, `+3 tháng`, `+12 tháng`) or custom date + required `reason` input calling `extendShopSubscription`.
- [ ] **Step 2: Add Test SMTP & Broadcast UI to `PlatformSystemPage.tsx`**
  - Add a compact "Kiểm tra gửi Email (SMTP)" card (email input + "Gửi email thử" button, auto-refreshing Outbox table).
  - Add a 3rd tab (or dedicated section) **"Thông báo Sàn (Broadcast)"** with scope selector (`Tất cả cửa hàng đang hoạt động` / `Chọn 1 cửa hàng`), `title`, `message`, and `AuditConfirmDialog` confirmation.
- [ ] **Step 3: Ensure `DashboardTopBar.tsx` renders `PLATFORM_ANNOUNCEMENT`**
  Verify the Shop Dashboard notification popover displays `title` and `message` for `templateCode === 'PLATFORM_ANNOUNCEMENT'` cleanly.
- [ ] **Step 4: Final Verification (BE + FE)**
  Run: `cd backend && ./mvnw test && npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: All backend tests pass and frontend typecheck + production build pass with 0 errors.
