# DịpXinh — Phase 8 Implementation Plan: Production Hardening, Admin Bootstrap, SMTP Email & 100% Clean Production FE (`H-01` → `H-10`)

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (recommended) or `superpowers:executing-plans` to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Khắc phục toàn bộ lỗi P0/P1/P2 từ đợt kiểm toán ngày `2026-12-13`, bổ sung **Platform Admin Env Bootstrap**, **Xác minh Email & Thông báo SMTP qua Outbox (`V14`)**, **gỡ bỏ hoàn toàn `frontend/src/devtools/`** để Frontend trở thành bản 100% Production sạch, chuẩn hóa kiến trúc Hexagonal/5-tầng và cứng hóa Docker/Nginx/Backup trước khi triển khai VPS Pilot.

**Architecture:**
- **Backend:** Giữ nguyên Modular Monolith (Spring Modulith) + Hexagonal 4 tầng (`domain` ← `application` ← `infrastructure`/`web`), bảo vệ cứng bằng ArchUnit trong `ArchitectureTest`. Gửi Email qua `spring-boot-starter-mail` (SMTP chuẩn, có adapter log-only cho `dev`/`test`) thông qua bảng `outbox_events` (`V9`) chạy nền có retry để lỗi mail không bao giờ làm hỏng giao dịch đơn hàng. Mọi thay đổi DB mới đi qua migration tiến **`V14`** (tuyệt đối không sửa `V1–V13`).
- **Frontend:** Chuyển thành **kiến trúc 4 tầng Production sạch (`app / domains / features / shared`)** — xóa hoàn toàn `devtools/`, `shared/api/` legacy và `shared/model/domain.ts`, mọi màn hình đọc 100% từ Backend thật.

**Tech Stack:** Java 21, Spring Boot 4.1.1, Spring Modulith 2.1.1, `spring-boot-starter-mail`, PostgreSQL 17 + Flyway (`V1–V14`), Testcontainers, ArchUnit, React 19, TypeScript, Vite 8, Tailwind CSS v4.

**Spec & Audit Sources:**
- [DipXinh_Phased_BE_FE_Implementation_Plan.md](./DipXinh_Phased_BE_FE_Implementation_Plan.md)
- [DipXinh_Frontend_Redesign_Implementation_Plan.md](./DipXinh_Frontend_Redesign_Implementation_Plan.md)
- [Backend_Architecture_Blueprint_Template.md](./Backend_Architecture_Blueprint_Template.md)

## Global Constraints

1. **Không sửa migration cũ `V1–V13`:** Mọi thay đổi schema thực hiện ở `V14__email_verification_tokens_and_idempotency_scope.sql` (backfill `email_verified_at = created_at` cho tài khoản đã tồn tại để không khóa user cũ).
2. **Zero hardcoded production secrets/passwords:** `DataInitializer` chỉ chạy với `@Profile({"dev", "local"})`; production khởi tạo Admin duy nhất qua `PlatformAdminBootstrap` đọc biến môi trường (không có default password trong code).
3. **Zero demo code in Frontend:** Xóa hoàn toàn `frontend/src/devtools/` và mọi nhánh `demoFallback` / `DEMO_ACCOUNTS` / slug cứng `aurora-boutique`. Không cài thêm package npm mới trên FE.
4. **SMTP chuẩn cấu hình qua `.env.prod`:** Khi `SMTP_HOST` rỗng (dev/test), hệ thống dùng `ConsoleEmailSenderAdapter` (chỉ log ở profile không phải `prod` hoặc ghi nhận mock cho test), không làm fail startup.
5. **Bắt buộc chạy kiểm chứng tươi (`mvn test` & `npm --prefix frontend run typecheck && npm --prefix frontend run build`)** sau mỗi task trước khi commit.

## Review Focus (Các kịch bản lỗi thực tế phải có test khóa cứng)

1. Đơn bán (`SaleOrder`) quá hạn 30 phút bị job `SaleHoldExpirationService` quét VÀ bị khách gọi `report-transfer` / nhân viên gọi `confirm-payment` → **không deadlock, không `TransactionRequiredException`, trả `400 HOLD_EXPIRED` và giải phóng `quantity_reserved` về `0`**.
2. Trả đồ thuê có `lateFee + damageFee > depositCollected` (ví dụ cọc 500k, phạt 800k, khách đóng bù 300k) → `deposit_accounts` sau khi đóng đơn bằng **`0` (không âm)** và ghi đủ `APPLY_CHARGE (-500k)` + `EXTRA_CHARGE (+300k)`.
3. Hai khách khác nhau gửi cùng `Idempotency-Key` hoặc nhân viên gửi lại key cũ trên đơn khác → **không lộ PII của khách kia, không trả nhầm kết quả đơn cũ**.
4. `SHOP_STAFF` gọi `GET /v1/shops/{id}/reports/summary` (doanh thu tổng), `PUT /settings`, `POST /products`, `POST /sale-orders/{id}/cancel` (đơn `PAID`) → **đều bị chặn `403`**; trong khi vẫn xem được hàng đợi tác nghiệp hôm nay trên `TodayDeskPage`.
5. Đăng nhập bằng trình duyệt có `User-Agent` dài 160 ký tự, JWT hết hạn (trả `401` không phải `403`), tài khoản chưa xác minh email (trả `403 EMAIL_NOT_VERIFIED`), và đặt lịch thử đồ ẩn danh trùng SĐT khách cũ (không ghi đè tên khách, không lộ `contactEmail`).

---

## Tổng quan 10 Task (`H-01` → `H-10`)

| Task | Phạm vi | Trọng tâm chính | Phụ thuộc |
|---|---|---|---|
| **`H-01`** | BE `identity`, `shared` | `PlatformAdminBootstrap` (Cách A), `401` EntryPoint, cắt `User-Agent`, `role`/`isPlatformAdmin` trong Auth, vá security & session lifecycle | — |
| **`H-02`** | BE `V14`, `identity`, `notification`, `booking`, `operations`, `sales` | `V14` (`email_verified_at`, `user_action_tokens`, scope `idempotency_keys`), `spring-boot-starter-mail` + SMTP Outbox Worker, email kích hoạt/reset/mời NV & email giao dịch khách hàng | `H-01` |
| **`H-03`** | BE `sales`, `booking`, `finance`, `inventory`, `shared` | Vá self-invocation & self-deadlock `sales`, job expire `booking` + `FOR UPDATE` `reportTransfer`, vá âm sổ cái cọc, kiểm tra cọc lúc `handover`, vá `adjustRentalStock` & `commitSaleOut`, `GlobalExceptionHandler` & multipart 5MB | `H-02` |
| **`H-04`** | BE `operations`, `reporting`, `identity`, `catalog` | Vá PII leak & slot alignment/buffer/rate-limit `Fitting`, tách quyền doanh thu `STAFF` ở `reporting` + sửa lọc kỳ & `todayReturns`, sửa `GET /storefront/shops/{slug}` + `ShopStaffService` + `MediaUploadService` magic-bytes & `MediaResourceConfig` | `H-02` |
| **`H-05`** | FE `devtools`, `app`, `domains`, `shared` | **Xóa sạch `frontend/src/devtools/`**, gỡ toàn bộ `demoStore`/`DEMO_ACCOUNTS`/`aurora-boutique`, nối `QuickLookupDialog` API thật, xóa bypass `PlatformRoleGuard` & nút Demo `AccessDeniedPage`, xóa `shared/model/domain.ts` & `shared/api/shop.api.ts` | `H-01`, `H-04` |
| **`H-06`** | FE `shared/http`, `domains/*`, `features/auth`, `features/dashboard` | Vá 4 lỗi `client.ts` (`202`, `401` loop, `failedQueue` deadlock, `AbortError`, multipart upload), vá vòng lặp `ShopSelectorPage` & `switchShop` role, đồng bộ contract (`recordedAt`, `logout-all`, `change-password`, `shopBankAccountInfo`), tạo 3 trang còn thiếu (`/verify-email`, `/reset-password`, `/invitations/accept`) | `H-02`, `H-05` |
| **`H-07`** | FE `features/**` | Vá phí ship `RentCheckoutPage`/`PosSaleDrawer`/`SaleCartDrawer`, vá múi giờ UTC ở `TodayDeskPage`/`FinancePage`, vá RBAC UI (`Settings`/`Finance`/`Inventory`/`Orders`), vá sweep-line `RentalStockCalendarTab`, vá state reset/validation trên các Drawer/Modal | `H-04`, `H-06` |
| **`H-08`** | BE & FE Kiến trúc | Chuẩn hóa Hexagonal (`port/out`, tách Web DTO khỏi Application Service) cho `booking`/`inventory`/`operations`/`sales`/`finance`/`notification`/`reporting`/`catalog`, xóa `RentalUnitEntity` & module rỗng `pricing`/`saas`, thêm ArchUnit layer rules vào `ArchitectureTest`, dọn import rò biên trên FE | `H-03`, `H-04`, `H-07` |
| **`H-09`** | Infra, Docker, Nginx, Backup | `chmod +x backend/mvnw`, `exec` trong `backend/Dockerfile`, `X-Forwarded-Proto` + security headers trong `nginx.conf`, biến `SMTP_*`/`PLATFORM_ADMIN_BOOTSTRAP_*`/`APP_PUBLIC_URL` + frontend healthcheck trong `compose.prod.yaml` & `.env.prod.example`, vá `backup-postgres.sh` (atomic + `gzip -t` + backup `uploads_pilot_data`) | `H-02` |
| **`H-10`** | QA & Automated Tests | Mở rộng `DipXinhCriticalInvariantsTest` khóa cứng 100% case Review Focus + `FlywayMigrationTest` V1–V14 + `ArchitectureTest` (Modulith + ArchUnit) + kiểm chứng FE build sạch 0 `devtools` | `H-01` → `H-09` |

---

## Chi tiết từng Task

### Task `H-01`: Platform Admin Env Bootstrap (Cách A) & Auth/Security Hardening

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/DataInitializer.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/PlatformAdminBootstrap.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/security/SecurityConfig.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/AuthController.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/UserProfileResponse.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/AuthService.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/DefaultTenantGuard.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/repository/SpringDataAuthSessionRepository.java`
- Modify: `backend/src/main/resources/application.yaml`

**Interfaces:**
- Produces:
  - `UserProfileResponse(UUID id, String email, String displayName, boolean platformAdmin, boolean emailVerified)` (và vẫn giữ tương thích các caller nội bộ).
  - Config properties: `app.security.bootstrap-admin.email`, `app.security.bootstrap-admin.password`, `app.security.bootstrap-admin.display-name`.

- [ ] **Step 1:** Gắn `@Profile({"dev", "local"})` cho `DataInitializer.java` để tuyệt đối không seed `123456` / `aurora-boutique` ở môi trường `prod` hay `test`.
- [ ] **Step 2:** Tạo `PlatformAdminBootstrap` (`ApplicationRunner`): đọc `app.security.bootstrap-admin.{email,password,display-name}`. Nếu cả `email` và `password` không rỗng: validate `password.length() >= 12` (fail-fast khi khởi động nếu mật khẩu yếu), kiểm tra `appUserRepository.existsByEmail(email)` — chỉ tạo user `ACTIVE` + `emailVerifiedAt = now` đúng 1 lần nếu chưa tồn tại (idempotent, không ghi đè mật khẩu cũ). Tự động coi email bootstrap thuộc tập Platform Admin cùng với `app.security.platform-admin-emails`.
- [ ] **Step 3:** Trong `SecurityConfig.java`: cấu hình `.exceptionHandling(...)` với `authenticationEntryPoint` trả **HTTP `401`** RFC-9457 `ProblemDetail` (`code: "UNAUTHORIZED"`) và `accessDeniedHandler` trả **HTTP `403`** `ProblemDetail` (`code: "FORBIDDEN"`). Chỉ `permitAll()` Swagger (`/v3/api-docs/**`, `/swagger*`) khi không ở profile `prod` (và tắt `springdoc.api-docs.enabled` / `swagger-ui.enabled` qua env `SWAGGER_ENABLED:false` trên prod).
- [ ] **Step 4:** Trong `AuthController.java` & `AuthService.java`:
  - Cắt `clientLabel` (từ `User-Agent`) tối đa `120` ký tự trước khi lưu `auth_sessions`.
  - Bổ sung `boolean platformAdmin` & `boolean emailVerified` vào `UserProfileResponse` (dùng cùng logic check `platformAdminEmails` với `DefaultTenantGuard`).
  - Trong `AuthService.refresh()`: khóa `FOR UPDATE` trên `auth_sessions` trước khi xoay vòng refresh token; kiểm tra `user.canLogin()`; tách rõ hết hạn tự nhiên (`!session.isActive(now) && session.revokedAt() == null` → `401 SESSION_EXPIRED`, **không** đánh dấu `REUSE_DETECTED`) với replay token thực sự (`usedAt != null || revokedAt != null`). Thống nhất điều kiện biên `!now.isBefore(oldToken.expiresAt())`.
  - Trong `AuthService.logoutByRefreshToken()` & `logout()`: không ghi đè `revocation_reason` nếu session đã bị thu hồi trước đó.
  - Trong `AuthController.revokeSession()` (`DELETE /v1/auth/sessions/{id}`): xóa cookie `refreshToken` nếu session bị thu hồi là phiên hiện tại.
  - Trong `DefaultTenantGuard`: kiểm tra `user.canLogin()` trước khi cấp quyền `requireRole` / `requirePlatformAdmin`.
  - Xóa/hạ log plaintext `rawToken` trong `AuthService` & `ShopStaffService` (chỉ in khi ở profile `dev`/`local`).
- [ ] **Step 5:** Chạy `cd backend && mvn test` xác nhận biên dịch và test hiện hữu pass.

---

### Task `H-02`: Migration `V14`, Xác Minh Email (Chặn Login Đến Khi Kích Hoạt) & SMTP Outbox Worker

**Files:**
- Modify: `backend/pom.xml` (thêm `spring-boot-starter-mail`)
- Create: `backend/src/main/resources/db/migration/V14__email_verification_tokens_and_idempotency_scope.sql`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/entity/UserActionTokenEntity.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/repository/SpringDataUserActionTokenRepository.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/infrastructure/entity/AppUserEntity.java`, `AppUser.java`, `AuthService.java`, `AuthController.java`
- Create: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/{VerifyEmailRequest,ResendVerificationRequest}.java`
- Create: `backend/src/main/java/com/dipxinh/notification/api/EmailOutboxApi.java`
- Create: `backend/src/main/java/com/dipxinh/notification/internal/application/port/out/EmailSenderPort.java`
- Create: `backend/src/main/java/com/dipxinh/notification/internal/application/service/{DefaultEmailOutboxApi,EmailOutboxWorker,EmailTemplateRenderer}.java`
- Create: `backend/src/main/java/com/dipxinh/notification/internal/infrastructure/{entity/OutboxEventEntity,repository/SpringDataOutboxEventRepository,mail/SmtpEmailSenderAdapter,mail/ConsoleEmailSenderAdapter}.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/ShopStaffService.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalBookingService.java`
- Modify: `backend/src/main/java/com/dipxinh/operations/internal/application/service/FittingService.java`
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/application/service/SaleOrderService.java`
- Modify: `backend/src/main/resources/application.yaml`

**Interfaces:**
- Produces:
  - `POST /v1/auth/verify-email` (`{ token }`) → `200 OK`
  - `POST /v1/auth/resend-verification` (`{ email }`) → `202 Accepted` (rate-limited, không lộ email tồn tại hay không)
  - `EmailOutboxApi.enqueueEmail(UUID shopId, String eventType, UUID aggregateId, String toEmail, String subject, String htmlBody, String textBody)`
  - Config properties: `app.public-url` (`APP_PUBLIC_URL`), `app.mail.enabled`, `app.mail.from`, `app.mail.require-email-verification` (`true` mặc định, có thể tắt riêng ở test setup cũ nếu cần), `spring.mail.{host,port,username,password,properties.mail.smtp.*}`.

- [ ] **Step 1:** Thêm `spring-boot-starter-mail` vào `backend/pom.xml` và khai báo cấu hình `spring.mail.*` + `app.mail.*` + `app.public-url` trong `application.yaml`.
- [ ] **Step 2:** Tạo migration `V14__email_verification_tokens_and_idempotency_scope.sql`:
  - `ALTER TABLE app_users ADD COLUMN IF NOT EXISTS email_verified_at timestamptz;` + `UPDATE app_users SET email_verified_at = created_at WHERE email_verified_at IS NULL;`
  - Tạo bảng `user_action_tokens(id uuid PK, user_id uuid NOT NULL REFERENCES app_users(id) ON DELETE CASCADE, token_type varchar(32) CHECK (token_type IN ('EMAIL_VERIFY','PASSWORD_RESET')), token_hash char(64) NOT NULL UNIQUE, expires_at timestamptz NOT NULL, used_at timestamptz, created_at timestamptz NOT NULL DEFAULT now())` + index `(user_id, token_type, created_at DESC)`.
  - Mở rộng `order_idempotency_keys` & `sale_idempotency_keys`: thêm `actor_user_id uuid`, `target_order_id uuid`.
- [ ] **Step 3:** Xây hạ tầng gửi email qua `outbox_events` trong module `notification`:
  - `DefaultEmailOutboxApi.enqueueEmail(...)` lưu bản ghi `PENDING` vào `outbox_events` trong cùng transaction nghiệp vụ.
  - `EmailOutboxWorker` (`@Scheduled(fixedDelay = 10_000L)`): lấy batch tối đa 20 event `PENDING` đến hạn (`next_attempt_at <= now`) bằng `FOR UPDATE SKIP LOCKED`, gọi `EmailSenderPort.send(...)`, cập nhật `PUBLISHED` hoặc tăng `attempts` + backoff (`1m, 5m, 15m, 60m`, quá 5 lần đánh `FAILED`).
  - `SmtpEmailSenderAdapter` (kích hoạt khi `app.mail.enabled=true` và `spring.mail.host` không rỗng) dùng `JavaMailSender` (`MimeMessageHelper` UTF-8 HTML + text fallback).
  - `ConsoleEmailSenderAdapter` (fallback mặc định khi chưa cấu hình `SMTP_HOST`) chỉ log tiêu đề/người nhận (ẩn token ở `prod`).
- [ ] **Step 4:** Chuyển `forgot-password` / `reset-password` sang `user_action_tokens` (xóa hoàn toàn `ConcurrentHashMap passwordResetTokens`), kiểm tra `user.canLogin()` trong `resetPassword`, và thêm luồng **Kích hoạt tài khoản**:
  - `POST /v1/auth/register`: tạo user với `email_verified_at = null`, sinh token `EMAIL_VERIFY` (hiệu lực 24h), đưa email link `${APP_PUBLIC_URL}/verify-email?token=...` vào `EmailOutboxApi`, trả `201` kèm `{ emailVerificationRequired: true }`.
  - `POST /v1/auth/login`: nếu `app.mail.require-email-verification=true` và `user.emailVerifiedAt() == null` → trả `403` với `code = "EMAIL_NOT_VERIFIED"`.
  - `POST /v1/auth/verify-email` (`permitAll`): xác thực token hash, đánh dấu `used_at = now` + `app_users.email_verified_at = now`.
  - `POST /v1/auth/resend-verification` (`permitAll`): giới hạn tối đa 1 lần / 60 giây theo `user_id`, vô hiệu token cũ, gửi link mới.
- [ ] **Step 5:** Gắn `EmailOutboxApi` cho các sự kiện nghiệp vụ cốt lõi:
  - `ShopStaffService.createInvitation` → gửi email mời nhân sự kèm link `${APP_PUBLIC_URL}/invitations/accept?token=...`.
  - `RentalBookingService`: email xác nhận tạo đơn giữ chỗ (mã đơn, số tiền cọc 30%, thông tin CK shop), email xác nhận đã duyệt cọc (`CONFIRMED`), email biên nhận trả đồ & hoàn cọc (`COMPLETED`).
  - `FittingService`: email xác nhận lịch hẹn thử đồ (nếu khách có nhập `customerEmail`).
  - `SaleOrderService`: email xác nhận đơn mua (mã đơn, tổng tiền, thông tin CK), email xác nhận thanh toán (`PAID`).
- [ ] **Step 6:** Cập nhật `FlywayMigrationTest` verify V1–V14 và chạy `cd backend && mvn test`.

---

### Task `H-03`: Vá Deadlock, Overbooking, Âm Sổ Cái Cọc, Validation & Multipart 5MB

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/application/service/{SaleHoldExpirationService,SaleOrderService}.java`
- Create: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalHoldExpirationService.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalBookingService.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/infrastructure/repository/SpringDataRentalOrderRepository.java`
- Modify: `backend/src/main/java/com/dipxinh/finance/internal/application/service/DefaultRentalFinanceApi.java`
- Modify: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/{InventoryService,DefaultSaleStockApi,RentalAvailabilityService}.java`
- Modify: `backend/src/main/java/com/dipxinh/inventory/internal/infrastructure/entity/SaleStockEntity.java`
- Modify: `backend/src/main/java/com/dipxinh/shared/internal/web/GlobalExceptionHandler.java`
- Modify: `backend/src/main/resources/application.yaml`

- [ ] **Step 1:** Vá **self-invocation & self-deadlock** ở `sales`:
  - Tách phương thức nội bộ `expireLockedOrderInCurrentTx(SaleOrderEntity order, Instant now)` (yêu cầu `Propagation.MANDATORY`, thao tác thẳng trên entity đã khóa `FOR UPDATE`, **không** mở `REQUIRES_NEW` mới).
  - Trong `SaleHoldExpirationService`: inject `TransactionTemplate` (hoặc tách `SaleSingleOrderExpirer` bean riêng) để mỗi `orderId` trong `@Scheduled releaseExpiredHolds()` chạy đúng trong 1 transaction riêng biệt, có `try/catch` từng đơn để 1 đơn lỗi không chặn cả batch.
  - Trong `SaleOrderService.reportTransfer()` và `confirmPayment()`: khi đơn quá hạn 30p, chạy `expireLockedOrderInCurrentTx` (hoặc persist trạng thái `EXPIRED` qua `noRollbackFor` / `TransactionTemplate` **sau** khi kết thúc tx giữ lock — tuyệt đối không lồng `REQUIRES_NEW` lên cùng dòng đang khóa `FOR UPDATE`!) rồi trả `400 HOLD_EXPIRED`.
  - Bổ sung lazy release đơn bán quá hạn trước khi `reserveStock`/`commitSaleOut` trong `checkoutStorefront` & `createPosSale`.
- [ ] **Step 2:** Vá **overbooking, rollback & quy tắc giao/hủy** ở `booking`:
  - Tạo `RentalHoldExpirationService` (`@Scheduled(fixedDelay = 60_000L)`) tự động giải phóng đơn thuê quá hạn 15 phút.
  - Trong `SpringDataRentalOrderRepository.expireStaleHolds`: tăng `o.version = o.version + 1` trong câu `UPDATE`.
  - Trong `RentalBookingService.reportTransfer()`: đổi sang `findForUpdateById(orderId)` (khóa `FOR UPDATE`).
  - Trong `RentalBookingService.confirmAdvance()`: không để rollback nuốt `order.expire(now)` (dùng `noRollbackFor` hoặc tách tx expire trước khi ném `HOLD_EXPIRED`).
  - Trong `RentalBookingService.handoverOrder()`: bắt buộc `depositCollected.compareTo(order.getDepositRequired()) >= 0` (trả `400 INSUFFICIENT_DEPOSIT` nếu thu thiếu cọc thế chân).
  - Trong `RentalBookingService.cancelOrder()`: yêu cầu quyền `MANAGER` khi ghi đè cờ `refundAdvance` trái quy tắc `48h`; bổ sung trường `advanceRefunded` vào `RentalOrderResponse`.
  - Validate `pickupAt` không trong quá khứ (đơn storefront), giới hạn cửa sổ thuê tối đa (VD `90 ngày`), bắt buộc `deliveryAddress` khi `pickupMethod = LOCAL_DELIVERY`, kiểm tra `blockEndAt.isAfter(now)` ở `releaseBufferEarly`, validate `paymentMethod` hợp lệ thay vì ép `"CASH"`, chống integer overflow bằng `Math.addExact` khi gộp `variantId` trùng lặp, và retry nếu va chạm `public_code`.
- [ ] **Step 3:** Vá **sổ cái tiền cọc bị âm** ở `DefaultRentalFinanceApi.java`:
  - Tính `appliedFromDeposit = totalFees.min(depositCollected)` (tức `totalFees.subtract(extraChargeCollected)`). Chỉ ghi `deposit_movements(APPLY_CHARGE)` bằng `appliedFromDeposit.negate()` để số dư tài khoản cọc sau khi tất toán luôn `= 0` (không bao giờ âm).
- [ ] **Step 4:** Vá **Idempotency scope & race condition** ở cả `booking` và `sales`:
  - Validate độ dài `Idempotency-Key <= 80` ký tự (`400 INVALID_IDEMPOTENCY_KEY`).
  - Khi lưu/tra `order_idempotency_keys` & `sale_idempotency_keys`, kiểm tra khớp `actor_user_id` (chống Khách B đọc trộm đơn Khách A) và `target_order_id` với thao tác theo đơn (chống replay nhầm đơn `order1` lên `order2` → trả `409 IDEMPOTENCY_KEY_CONFLICT`).
  - Dùng `INSERT ... ON CONFLICT DO NOTHING` / xử lý `DataIntegrityViolationException` thay cho `if (!existsById) save(...)` để chặn hoàn toàn nhân đôi đơn song song.
- [ ] **Step 5:** Vá **Kho thuê & Kho bán** trong `inventory`:
  - `InventoryService.adjustRentalStock()`: trước khi giảm `quantity_total` hoặc tăng `quantity_maintenance`, kiểm tra `newUsable >= peakBookedQuantity` trên các đơn đang hiệu lực/tương lai (`409 RENTAL_STOCK_IN_USE`); nếu cả `totalDelta` và `maintenanceDelta` khác 0 thì ghi đủ 2 dòng `inventory_movements`.
  - `DefaultSaleStockApi.commitSaleOut(..., releaseReserved=true)`: bắt buộc `entity.getQuantityReserved() >= quantity` (`409 RESERVATION_EXPIRED_OR_MISMATCH`), bỏ `Math.max(0, ...)` âm thầm trong `SaleStockEntity.release()`.
  - `RentalAvailabilityService`: kiểm tra `product.supportsRental()`, chặn `pickupAt` quá khứ, đồng nhất làm tròn 30% cọc trên `lineRentalTotal` khớp `RentalBookingService`, sửa overdue end-time dùng `GREATEST(COALESCE(block_end_at, ...), now + defaultBufferHours)`.
- [ ] **Step 6:** Vá `GlobalExceptionHandler.java` & `application.yaml`:
  - Thêm handlers cho `MethodArgumentTypeMismatchException` (400), `MissingServletRequestParameterException` (400), `MaxUploadSizeExceededException` (413), `HttpRequestMethodNotSupportedException` (405), `NoResourceFoundException` (404), `DataIntegrityViolationException` (409).
  - Thêm `spring.servlet.multipart.max-file-size: 5MB`, `max-request-size: 10MB`, `server.forward-headers-strategy: native` vào `application.yaml`.
  - Bổ sung `@Valid` & `@Size`/`@Email` trên các Controller/DTO đang thiếu (`ShopSettingsController`, `ShopStaffController`, `InventoryController`, `CustomerSaleOrderController`, `ShopSaleOrderController`).

---

### Task `H-04`: Vá PII Leak Fitting, Phân Quyền Báo Cáo `STAFF`, Storefront Shop & Catalog/Media

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/operations/internal/application/service/FittingService.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/DefaultCustomerDirectoryApi.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/application/service/ShopReportingService.java`
- Modify: `backend/src/main/java/com/dipxinh/reporting/internal/web/ShopReportingController.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/{ShopController,dto/StorefrontShopResponse}.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/application/service/{ShopStaffService,ShopSettingsService,PlatformShopService}.java`
- Modify: `backend/src/main/java/com/dipxinh/catalog/internal/application/service/{CategoryService,ProductService,MediaUploadService}.java`
- Modify: `backend/src/main/java/com/dipxinh/catalog/internal/infrastructure/MediaResourceConfig.java`
- Modify: `backend/src/main/java/com/dipxinh/notification/internal/application/service/ShopNotificationService.java`

- [ ] **Step 1:** Vá **PII Leak, Slot Alignment & Rate-Limiter** ở `FittingService`:
  - Với endpoint ẩn danh `POST /v1/storefront/shops/{slug}/fitting-appointments`: **không ghi đè** `contactName`/`contactEmail` của `CustomerProfile` đã tồn tại (lưu tên/SĐT khách nhập trên chính lịch hẹn hoặc chỉ tạo profile mới nếu chưa có) và **không trả `contactEmail` của hồ sơ cũ** về response ẩn danh `201`.
  - Kiểm tra căn chỉnh khung giờ: `(startsAt - openTime) % (slotMinutes + bufferMinutes) == 0` với giây/nano bằng `0`, và áp dụng `bufferMinutes` đồng nhất trong cả `getStorefrontSlots` lẫn `bookStorefrontFitting`.
  - Chặn chuyển `NO_SHOW` ngược lại `CONFIRMED`/`PENDING` (hoặc khóa `fitting_policies` `FOR UPDATE` kiểm tra lại `capacity`).
  - Lọc `endsAt > now` khi đếm `MAX_ACTIVE_PER_CUSTOMER = 3`.
  - Dọn các key hết hạn định kỳ trong `ipBurstTracker` (tránh OOM) và tin vào `httpRequest.getRemoteAddr()` sau khi đã bật `server.forward-headers-strategy: native`.
- [ ] **Step 2:** Vá **Phân quyền & Độ chính xác** ở `ShopReportingService`:
  - Tách rõ 2 quyền:
    - `GET /v1/shops/{shopId}/reports/summary`: yêu cầu **`ShopRoleCode.MANAGER`** (chặn `STAFF` trả `403` đúng quy tắc Phase 2!).
    - `GET /v1/shops/{shopId}/reports/today-desk` (endpoint mới cho `TodayDeskPage`): cho phép `ShopRoleCode.STAFF`, chỉ trả hàng đợi tác nghiệp (`pendingRentalOrders`, `pendingSaleOrders`, `todayPickups`, `todayReturns`, `todayFittings`), **không trả bất kỳ con số doanh thu nào**.
  - Sửa `todayReturns` lấy cả đơn `IN_PROGRESS` quá hạn (`r.return_due_at < todayEnd`, gồm cả overdue từ hôm trước).
  - Loại bỏ đơn `PENDING_PAYMENT` giữ chỗ đã hết hạn khỏi `pendingRentalOrders`, `pendingSaleOrders`, `todayPickups`.
  - Tính doanh thu thuê theo kỳ dựa trên mốc phát sinh thực tế (`payment_transactions.created_at` trong khoảng `[from, to]`) thay vì `COALESCE(settled_at, handed_over_at, ...)` để doanh thu lịch sử không bị nhảy ngược khi đơn chuyển trạng thái.
- [ ] **Step 3:** Sửa `GET /v1/storefront/shops/{slug}`:
  - Chặn shop `SUSPENDED` hoặc `store_enabled = false` (trả `404`), bỏ `ownerUserId` khỏi response public, trả thêm metadata storefront thật (`storefrontTheme`, `shippingFee`, `freeShippingThreshold`, `businessHours`, `postReturnBufferHours`) để Storefront hiển thị đúng branding & freeship của shop.
- [ ] **Step 4:** Vá các lỗi còn lại ở `identity`, `catalog`, `notification`:
  - `ShopStaffService`: không để rollback nuốt trạng thái `"EXPIRED"` trong `acceptInvitation`; chặn `acceptInvitation` khi shop `SUSPENDED`; cấm `MANAGER` thu hồi lời mời `MANAGER` của `OWNER`; sửa `staff_limit == 0` / `product_limit == 0` nghĩa là giới hạn 0 (chỉ không giới hạn khi `null` hoặc `< 0`).
  - `ShopSettingsService`: cho phép xóa `freeShippingThreshold` về `null`; validate `currency` (3 ký tự), `ZoneId.of(timeZone)`, cú pháp JSON hợp lệ cho `businessHours`/`bankAccountInfo`/`storefrontTheme`.
  - `CategoryService`: chặn vòng lặp nhiều cấp (`A -> B -> A`) và chặn xóa danh mục đang có con hoặc sản phẩm (`409 CATEGORY_IN_USE`).
  - `ProductService`: validate `rentalBasePrice > 0` khi `supportsRental = true`, `salePrice > 0` khi `supportsSale = true`, `compareAtSalePrice >= salePrice`, kiểm tra trùng `variantSku` trong cùng request, và xử lý N+1 batch query cho variants.
  - `MediaUploadService` & `MediaResourceConfig`: kiểm tra magic bytes (JPEG/PNG/WebP thực tế, chống MIME spoofing) và đảm bảo `uploadRoot.toUri().toString()` luôn kết thúc bằng `/` (kể cả khi thư mục `uploads/` chưa tồn tại lúc boot).
  - `ShopNotificationService`: hash `dedupeKey` bằng SHA-256 khi vượt 140 ký tự thay vì cắt cụt `recipientId`.

---

### Task `H-05`: Xóa Sạch `frontend/src/devtools/` & Đưa FE Thành 100% Production Thuần

**Files:**
- Delete: `frontend/src/devtools/` (toàn bộ thư mục: `demo-store.ts`, `DevSimulatorToolbar.tsx`, `UIShowcasePage.tsx`, `index.ts`)
- Delete: `frontend/src/shared/http/demoFallback.ts`, `frontend/src/shared/api/shop.api.ts`, `frontend/src/shared/api/index.ts`, `frontend/src/shared/model/domain.ts`, `frontend/src/shared/motion/gsap-utils.ts`
- Move/Consolidate: `frontend/src/shared/api/{client,token-manager,types}.ts` → `frontend/src/shared/http/` (xóa thư mục `shared/api/` sau khi gộp)
- Modify: `frontend/src/domains/auth/{auth.types.ts,AuthContext.tsx,auth.api.ts}`
- Modify: `frontend/src/domains/tenant/{tenant.types.ts,shop.api.ts,staff.api.ts}`
- Modify: `frontend/src/domains/{catalog,rental,sales,reporting}/*.api.ts`
- Modify: `frontend/src/app/{App.tsx,router/AppRouter.tsx,guards/PlatformRoleGuard.tsx}`
- Modify: `frontend/src/app/layouts/{ShopDashboardLayout,StorefrontLayout,PlatformAdminLayout,AppHeader,components/QuickLookupDialog}.tsx`
- Modify: `frontend/src/app/pages/{AccessDeniedPage,NotFoundPage,ServerErrorPage}.tsx`
- Modify: `frontend/src/features/auth/pages/{LoginPage,RegisterPage}.tsx`, `frontend/src/features/dashboard/customers-staff/CreateShopDialog.tsx`

- [ ] **Step 1:** Chuyển `type Shop`, `ShopStatus` sang `domains/tenant/tenant.types.ts` và `type UserRole` sang `domains/auth/auth.types.ts`; cập nhật toàn bộ import từ `@/shared/model/domain` sang domain tương ứng rồi xóa `frontend/src/shared/model/domain.ts`.
- [ ] **Step 2:** Xóa toàn bộ nhánh fallback `demoStore` khỏi 9 file trong `domains/*`, xóa `DEMO_ACCOUNTS` & `ACCEPTED_OFFLINE_PASSWORDS` khỏi `AuthContext.tsx`, xóa `demoFallback.ts`, xóa `frontend/src/devtools/` và gỡ `/showcase` + `DevSimulatorToolbar` khỏi `AppRouter.tsx`.
- [ ] **Step 3:** Chuyển toàn bộ tầng `app/` sang dữ liệu thật 100%:
  - `ShopDashboardLayout.tsx`: resolve `shop` & `currentRole` trực tiếp từ `useAuth()` (`shops`, `currentShop`, `roleCode` thật từ `/v1/me/shops`), gọi `reportingApi.getTodayDesk(shop.id)` cho badge đơn chờ (xóa fallback `'shop-aurora-01'` và status QR cũ).
  - `QuickLookupDialog.tsx` (`⌘K`): gọi API thật (`bookingApi.listOrders({ search })` + `bookingApi.listCustomers({ search })`) có debounce `300ms`.
  - `StorefrontLayout.tsx`: khởi tạo `isLoadingShop = true` khi fetch `shopApi.getBySlug(slug)` (không còn nháy 404), áp dụng `storefrontTheme` thật từ BE, truyền `freeShippingThreshold` thật xuống `SaleCartDrawer`.
  - `PlatformRoleGuard.tsx`: **xóa cửa hậu `?role=PLATFORM_ADMIN`**, chờ `isLoading === false` từ `useAuth()`, kiểm tra `user?.isPlatformAdmin`.
  - `AccessDeniedPage.tsx`: **xóa nút `"Chuyển Role Admin (Demo)"`**.
  - `App.tsx`, `AppRouter.tsx`, `NotFoundPage.tsx`, `ServerErrorPage.tsx`, `LoginPage.tsx`, `CustomerOrdersPage.tsx`: gỡ sạch mọi hardcode `aurora-boutique`.
- [ ] **Step 4:** Dọn tàn dư QR & màu HEX cứng trong `PlatformAdminLayout.tsx`, `AppHeader.tsx`, `LoginPage.tsx`, `RegisterPage.tsx`, `CreateShopDialog.tsx`.
- [ ] **Step 5:** Xác minh `rg "devtools|demoStore|aurora-boutique|Mã QR|Kho QR|Lịch Trống QR" frontend/src` trả về **0 kết quả**.

---

### Task `H-06`: Vá HTTP Client, Auth State, Contracts FE–BE & Bổ Sung 3 Trang Còn Thiếu

**Files:**
- Modify: `frontend/src/shared/http/{client.ts,types.ts}`
- Modify: `frontend/src/domains/auth/{AuthContext.tsx,auth.api.ts,auth.types.ts}`
- Modify: `frontend/src/domains/catalog/{catalog.api.ts,catalog.types.ts}`
- Modify: `frontend/src/domains/tenant/{staff.api.ts,shop.api.ts}`
- Modify: `frontend/src/domains/sales/sales.api.ts`
- Create: `frontend/src/features/auth/pages/{VerifyEmailPage,ResetPasswordPage}.tsx`
- Create: `frontend/src/features/dashboard/customers-staff/AcceptInvitationPage.tsx`
- Modify: `frontend/src/features/auth/pages/{AccountSessionsPage,RegisterPage,LoginPage,ForgotPasswordPage}.tsx`
- Modify: `frontend/src/app/router/AppRouter.tsx`
- Modify: `frontend/src/features/dashboard/inventory/InventoryPage.tsx`
- Modify: `frontend/src/features/storefront/cart-sales/SaleCheckoutPage.tsx`

- [ ] **Step 1:** Vá `shared/http/client.ts`:
  - Xử lý an toàn mọi response `204`, `202`, `content-length: 0` hoặc body rỗng (đọc `text()` trước khi `JSON.parse`) → hết crash ở `forgot-password` / `resend-verification`.
  - Thêm cờ `_retried` chặn vòng lặp `401` vô tận; đặt `isRefreshing = false` **trước** `processQueue(...)` để chống deadlock; tôn trọng `skipAuth: true` khi gặp `401`.
  - Giữ nguyên `AbortError` (`if (err instanceof DOMException && err.name === 'AbortError') throw err;`) không bọc thành `isNetworkError`.
  - Thống nhất 1 biến môi trường `VITE_API_BASE_URL` (mặc định `''`, tránh lỗi `/v1/v1` — cập nhật `.env.example` & `.env.production`).
  - Thêm `apiClient.upload<T>(endpoint, formData)` và chuyển `catalog.api.ts` (`uploadMedia`) sang dùng `apiClient.upload` để có auto-refresh `401` + `ProblemDetail`.
- [ ] **Step 2:** Vá `AuthContext.tsx`:
  - Bọc `fetchUserShops` bằng `useCallback` → chấm dứt vòng lặp vô hạn `GET /v1/me/shops` trên `ShopSelectorPage`.
  - Xóa `inferRoleFromEmail()`, xác định vai trò chính xác từ `user.platformAdmin` + `roleCode` của shop đang chọn.
  - Cập nhật lại `user.role` khi gọi `switchShop(slug)`.
- [ ] **Step 3:** Xây 3 luồng trang còn thiếu và gắn vào `AppRouter.tsx`:
  - `/verify-email` (`VerifyEmailPage.tsx`): đọc `?token=...` gọi `POST /v1/auth/verify-email`, báo thành công và điều hướng `/login`; đồng thời thêm nút *"Gửi lại email kích hoạt"* ở `RegisterPage` & khi `LoginPage` nhận `403 EMAIL_NOT_VERIFIED`.
  - `/reset-password` (`ResetPasswordPage.tsx`): đọc `?token=...`, form nhập mật khẩu mới (validate `>= 8` ký tự) gọi `POST /v1/auth/reset-password`.
  - `/invitations/accept` (`AcceptInvitationPage.tsx`): đọc `?token=...` (nếu chưa login thì chuyển `/login?redirect=/invitations/accept?token=...`), gọi `POST /v1/invitations/accept`, làm mới `refreshShops()` và đưa vào `/dashboard/:slug`.
- [ ] **Step 4:** Đồng bộ contract còn lại:
  - `AccountSessionsPage.tsx`: đổi nhãn nút thành *"Đăng xuất khỏi tất cả thiết bị (gồm thiết bị này)"* và gọi `logout()` sau `logout-all` và `change-password`; đổi validation mật khẩu mới lên `minLength={8}`.
  - `catalog.types.ts` & `InventoryPage.tsx`: dùng `recordedAt` thay vì `createdAt`, suy ra badge loại kho từ `movementType` (`RENTAL_*` vs `SALE_*`).
  - `SaleCheckoutPage.tsx`: `JSON.parse(createdOrder.shopBankAccountInfo)` hiển thị gọn giống `RentCheckoutPage`.
  - Chuyển sinh `Idempotency-Key` ra state theo từng form/hành động (reset khi submit thành công hoặc payload đổi) thay vì sinh UUID mới mỗi lần click.

---

### Task `H-07`: Vá Logic Tính Toán, Múi Giờ Local, RBAC UI & Edge Cases trên `features/**`

**Files:**
- Modify: `frontend/src/shared/utils/datetime.ts` (thêm `getLocalDateString(date?: Date): string`)
- Modify: `frontend/src/features/dashboard/overview/TodayDeskPage.tsx`
- Modify: `frontend/src/features/dashboard/finance/FinancePage.tsx`
- Modify: `frontend/src/app/router/dashboard.routes.tsx`
- Modify: `frontend/src/features/dashboard/orders/{OrdersPage,PosSaleDrawer,WalkInPosDrawer,RentalOrderDetailDrawer}.tsx`
- Modify: `frontend/src/features/dashboard/inventory/{InventoryPage,ProductFormDrawer,AdjustRentalStockModal,AdjustSaleStockModal}.tsx`
- Modify: `frontend/src/features/dashboard/schedule/{SchedulePage,RentalStockCalendarTab}.tsx`
- Modify: `frontend/src/features/dashboard/customers-staff/{CustomersStaffPage,CreateShopDialog}.tsx`
- Modify: `frontend/src/features/dashboard/settings/ShopSettingsPage.tsx`
- Modify: `frontend/src/features/platform/PlatformTenantsPage.tsx`
- Modify: `frontend/src/features/storefront/booking/{RentCheckoutPage,FittingBookingPage}.tsx`
- Modify: `frontend/src/features/storefront/cart-sales/{SaleCartDrawer,SaleCheckoutPage}.tsx`
- Modify: `frontend/src/features/storefront/catalog/{ProductListPage,RentVsBuyPanel}.tsx`
- Modify: `frontend/src/features/storefront/customer-orders/CustomerOrdersPage.tsx`

- [ ] **Step 1:** Dùng `getLocalDateString()` thay thế `toISOString().slice(0, 10)` trong `TodayDeskPage.tsx` & `FinancePage.tsx` (hết lệch ngày 00:00–06:59 giờ VN). Chuyển `TodayDeskPage` sang gọi `reportingApi.getTodayDesk(shop.id)`.
- [ ] **Step 2:** Khóa RBAC UI khớp 100% BE:
  - Bọc `RoleGuard` (`['ROLE_SHOP_OWNER', 'ROLE_SHOP_MANAGER']`) cho `/dashboard/:shopSlug/settings` và `/dashboard/:shopSlug/finance` trong `dashboard.routes.tsx`.
  - Truyền `canCancelPaid` theo `currentRole` vào `SaleOrdersTab` trong `OrdersPage.tsx`; ẩn nút tạo/sửa/xóa SP và điều chỉnh kho với `SHOP_STAFF` trong `InventoryPage.tsx`.
  - Sửa `CustomersStaffPage.tsx`: tự chuyển về tab `'customers'` khi đổi sang shop làm `STAFF` (hết màn hình trắng), thêm thao tác đổi role `STAFF ↔ MANAGER` cho `OWNER`, gửi `reason` từ `AuditConfirmDialog` ở cả `CustomersStaffPage` & `PlatformTenantsPage`.
- [ ] **Step 3:** Đồng bộ tính tiền & phí giao hàng FE ↔ BE:
  - `RentCheckoutPage.tsx`: đọc `shippingFee` & `freeShippingThreshold` thật của shop để tính `deliveryFee` và preview cọc 30% = `Math.round((rentalTotal + deliveryFee) * 0.3)` khớp BE; kiểm tra `draft.shopSlug === shop.slug`; khóa nút báo CK khi đồng hồ về `00:00`.
  - `PosSaleDrawer.tsx`: cộng `deliveryFee` thật vào *"Tổng tiền thu ngay"* khi chọn `LOCAL_DELIVERY`; reset `lines` khi đổi `shopId`.
  - `SaleCheckoutPage.tsx`: lắng nghe `SALE_CART_UPDATED_EVENT` và `shopSlug` đổi; khóa nút báo CK khi hết 30 phút.
- [ ] **Step 4:** Vá các lỗi state/validation/logic còn lại:
  - `RentalStockCalendarTab.tsx`: áp dụng thuật toán sweep-line trong khung 24h của từng ngày và loại bỏ đơn giữ chỗ quá `holdExpiresAt`.
  - `WalkInPosDrawer.tsx`: reset form khi đóng/đổi `shopId`, validate ngày không rỗng & `returnDueAt > pickupAt`, bắt buộc `deliveryAddress` khi chọn `LOCAL_DELIVERY`.
  - `ShopSettingsPage.tsx`: hiển thị `<ErrorState>` khi tải settings lỗi (không cho bấm Lưu ghi đè rỗng), giữ nguyên `bufferMinutes` từ BE.
  - `CustomerOrdersPage.tsx`: hiển thị thông tin ngân hàng cho đơn `PENDING_PAYMENT`, chỉ hiển thị `depositCollected` thật ở dòng *"Cọc thế chân đang giữ"*, xóa hàm `handleReportSaleTransfer` copy-paste thừa.
  - `ProductListPage.tsx`: sửa `getMinPrice` ưu tiên `salePrice` khi `mode === 'SALE'`, reset `categoryId` khi đổi shop.
  - `RentVsBuyPanel.tsx`: chặn ngày quá khứ ở chế độ Thuê, chặn vượt tồn kho ở chế độ Mua.
  - `AdjustRentalStockModal.tsx` & `AdjustSaleStockModal.tsx`: validate không cho delta = 0, không cho âm hoặc `maintenance > total` / `onHand < reserved`.
  - `ProductFormDrawer.tsx`: chặn `accept="image/jpeg,image/png,image/webp"`, hiện nút xóa ảnh trên mobile, validate giá > 0 theo mode bật.
  - `FittingBookingPage.tsx`: dùng `AbortController` khi đổi ngày nhanh, reset `selectedVariantIds` khi đổi shop.
  - `CreateShopDialog.tsx`: tránh double-navigation.

---

### Task `H-08`: Chuẩn Hóa Kiến Trúc Hexagonal (BE), Xóa Code Chết & ArchUnit Layer Rules

**Files:**
- Delete: `backend/src/main/java/com/dipxinh/inventory/internal/domain/{RentalUnit,PhysicalCondition}.java`, `backend/src/main/java/com/dipxinh/inventory/internal/infrastructure/entity/RentalUnitEntity.java`, `backend/src/main/java/com/dipxinh/sales/internal/domain/SalePaymentMethod.java`, `backend/src/main/java/com/dipxinh/{pricing,saas}/package-info.java`
- Refactor: các tầng `port/out` + `infrastructure/repository/*Adapter` + tách Web DTO khỏi `application/service` cho `catalog` (`ProductService`, `MediaUploadService` → `MediaStoragePort`), `inventory`, `booking`, `finance`, `operations`, `sales`, `notification`, `reporting`.
- Modify: `backend/src/test/java/com/dipxinh/ArchitectureTest.java`
- Modify: các file FE còn import rò biên (`features/` import `@/shared/http` hoặc cross-subfeature relative import → chuyển `ApiClientError` re-export hoặc tách component dùng chung sang `domains/` / `shared/`).

- [ ] **Step 1:** Xóa code QR chết (`RentalUnit*`, `PhysicalCondition`), enum chết `SalePaymentMethod` và 2 package rỗng `pricing`, `saas`.
- [ ] **Step 2:** Chuẩn hóa ranh giới tầng trong từng module BE theo [Backend_Architecture_Blueprint_Template.md](file:///home/hoanglong/Projects/Project-Ca-Nhan/DipXinh/Codex-plans/Backend_Architecture_Blueprint_Template.md):
  - `Controller` (tầng `web`) chuyển `Request DTO` → `Command` (tầng `application`) và map `Result` → `Response DTO` (Application Service không import `*.web.dto.*` hay `MultipartFile`).
  - `Application Service` chỉ giao tiếp qua `port/out/*` (không inject trực tiếp `SpringData*Repository`, `JdbcTemplate`, `EntityManager`, `Files`).
  - Tách logic state transition của `RentalOrder` ra Domain/Service, để JPA Entity chỉ làm persistence mapping.
- [ ] **Step 3:** Bổ sung **ArchUnit layer rules** vào `ArchitectureTest.java`:
  - `..internal.domain..` không được phụ thuộc `org.springframework..`, `jakarta.persistence..`, `..infrastructure..`, `..web..`.
  - `..internal.application..` không được phụ thuộc `..internal.web..`, `..internal.infrastructure..`, `org.springframework.jdbc..`, `jakarta.persistence..`.
  - `..internal.web..` không được phụ thuộc `..internal.infrastructure..`.
  - Giữ `ApplicationModules.of(DipXinhApplication.class).verify()` xanh (cập nhật số lượng module thực sau khi bỏ `pricing`/`saas`).
- [ ] **Step 4:** Dọn 3 import `@/shared/http` và 4 cross-subfeature import trong `frontend/src/features/`.

---

### Task `H-09`: Cứng Hóa Infra, Docker, Nginx, Backup & Cấu Hình SMTP `.env.prod`

**Files:**
- Chmod: `backend/mvnw` (`chmod +x`)
- Modify: `backend/Dockerfile`
- Modify: `frontend/nginx.conf`
- Modify: `infra/docker/compose.prod.yaml`
- Modify: `infra/docker/.env.prod.example`
- Modify: `infra/scripts/backup-postgres.sh`

- [ ] **Step 1:** Cấp quyền thực thi `chmod +x backend/mvnw`.
- [ ] **Step 2:** Sửa `backend/Dockerfile`: đổi `ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]` để nhận `SIGTERM` graceful shutdown; thu hẹp lệnh `COPY` artifact tránh trùng plain jar.
- [ ] **Step 3:** Sửa `frontend/nginx.conf`:
  - Dùng `map $http_x_forwarded_proto $forwarded_proto { default $http_x_forwarded_proto; "" $scheme; }` để không ghi đè `https` từ TLS proxy ở host.
  - Thêm security headers (`X-Content-Type-Options "nosniff"`, `X-Frame-Options "SAMEORIGIN"`, `Referrer-Policy "strict-origin-when-cross-origin"`), đặc biệt trên `location /uploads/`.
- [ ] **Step 4:** Cập nhật `infra/docker/compose.prod.yaml` & `infra/docker/.env.prod.example`:
  - Thêm biến cấu hình sẵn (để người dùng tự điền khi deploy): `SPRING_PROFILES_ACTIVE=prod`, `SWAGGER_ENABLED=false`, `APP_PUBLIC_URL`, `PLATFORM_ADMIN_BOOTSTRAP_EMAIL`, `PLATFORM_ADMIN_BOOTSTRAP_PASSWORD`, `MAIL_ENABLED`, `MAIL_FROM`, `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `SMTP_AUTH`, `SMTP_STARTTLS`.
  - Thêm `healthcheck` cho service `frontend` trong `compose.prod.yaml`.
- [ ] **Step 5:** Cứng hóa `infra/scripts/backup-postgres.sh`:
  - Đọc `.env.prod` bằng parser key-value an toàn (không dùng `source` trực tiếp).
  - Ghi dump vào file `.tmp` kèm `trap 'rm -f ...' ERR EXIT`, kiểm tra bằng `gzip -t` + `gzip -dc | head -c 1` xác nhận dữ liệu giải nén > 0 byte trước khi `mv` atomic.
  - Sao lưu thêm Docker volume ảnh `uploads_pilot_data` thành `uploads_YYYYMMDD_HHMMSS.tar.gz` cùng chu kỳ xoay vòng 14 ngày.
- [ ] **Step 6:** Chạy `docker compose --env-file infra/docker/.env.prod.example -f infra/docker/compose.prod.yaml config > /dev/null` và `bash -n infra/scripts/backup-postgres.sh`.

---

### Task `H-10`: Mở Rộng Bộ Automated Tests & Cổng Kiểm Chứng Cuối Trước Pilot

**Files:**
- Modify: `backend/src/test/java/com/dipxinh/DipXinhCriticalInvariantsTest.java`
- Modify: `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`
- Modify: `backend/src/test/java/com/dipxinh/ArchitectureTest.java`

- [ ] **Step 1:** Bổ sung các bài test tích hợp (Testcontainers PostgreSQL 17) khóa cứng toàn bộ lỗi vừa sửa:
  1. `saleHoldExpirationAndExpiredOrderActionsNeverDeadlock`: đơn bán quá hạn 30p → `SaleHoldExpirationService` nhả `quantity_reserved` về `0`; và gọi `report-transfer` / `confirm-payment` trên đơn quá hạn trả `400 HOLD_EXPIRED` (không treo, không 500).
  2. `rentalSettlementWhenFeesExceedDepositKeepsDepositLedgerZero`: cọc 500k, phí trễ + hỏng 800k → `depositRefunded = 0`, `extraCharge = 300k`, tổng `deposit_movements` bằng `0` (không âm).
  3. `idempotencyKeyPreventsCrossCustomerLeakAndWrongOrderReplay`: Khách B gửi trùng key của Khách A không thấy đơn Khách A; nhân viên gửi trùng key trên đơn khác nhận `409`.
  4. `staffCannotAccessShopRevenueOrSettingsButCanViewTodayDesk`: `STAFF` bị `403` ở `/reports/summary`, `/settings`, `/products`, `/sale-orders/{id}/cancel` (`PAID`), nhưng `200` ở `/reports/today-desk`.
  5. `anonymousFittingDoesNotOverwriteCustomerOrLeakEmail`: đặt thử ẩn danh trùng SĐT khách cũ không làm đổi `contactName` và không trả `contactEmail` trong response `201`.
  6. `authHardeningLongUserAgent401ExpiredJwtBootstrapAndEmailVerification`: login `User-Agent` 160 ký tự thành công, thiếu/hết hạn JWT trả `401` `ProblemDetail`, đăng ký mới chưa verify bị `403 EMAIL_NOT_VERIFIED`, verify token xong đăng nhập được và `outbox_events` có đủ email tương ứng.
- [ ] **Step 2:** Chạy toàn bộ cổng kiểm chứng tươi:
  - `cd backend && ./mvnw test` → **100% PASS** (`ArchitectureTest` + `FlywayMigrationTest` V1–V14 + `DipXinhCriticalInvariantsTest`).
  - `npm --prefix frontend run typecheck && npm --prefix frontend run build` → **0 lỗi**, không sinh chunk `DevSimulatorToolbar` / `UIShowcasePage`.
  - `rg "devtools|demoStore|aurora-boutique|Mã QR|Kho QR" frontend/src` → **0 kết quả**.
- [ ] **Step 3:** Cập nhật `.agents/memory/PROJECT_STATE.md` ghi nhận hoàn tất Phase 8 & sẵn sàng triển khai VPS Pilot.
