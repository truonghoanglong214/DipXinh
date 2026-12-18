# DipXinh Part 2 — Hybrid Guest Checkout, Public Order Tracking, COD & Storefront Polish Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Enable frictionless **Hybrid Guest Checkout** (Booqable/Shopify + Baymard industry standard) for both **Sales** and **Rentals** on Storefront, backed by public order lookup/self-service (`Mã đơn + SĐT` / secure token), anti-spam protection, COD for sales, public sale stock visibility, multi-item Rental Cart on FE, Shop contact info (phone/address/description), and Storefront bug fixes.

**Architecture:** Introduce a single forward migration `V17__guest_checkout_and_cod_support.sql` adding `tracking_token_hash` to `rental_orders` & `sale_orders`, expanding `sale_orders.payment_method` to include `COD`, and adding phone normalization support. Open `permitAll()` on Storefront checkout & public order tracking endpoints in `SecurityConfig` while reading `@AuthenticationPrincipal` optionally (attaching `userId` when logged in, creating/reusing `customer_profiles` with `user_id = NULL` when guest). Protect guest checkout from inventory-locking abuse via IP rate-limiting + max 2 concurrent `PENDING_PAYMENT` orders per normalized phone per shop.

**Tech Stack:** Java 21, Spring Boot (Spring Modulith), Flyway (`V17`), PostgreSQL 17, JUnit 5 + Testcontainers, React 19, TypeScript, Vite 8, Tailwind CSS v4.

**Spec:** Agreed in conversation on 2026-12-17 — Hybrid Guest Checkout for BOTH Buy & Rent (matching Booqable + Shopify + Baymard Institute best practices for independent Vietnamese fashion boutiques), with post-checkout optional account prompt and public `Mã đơn + SĐT` tracking.

---

## Global Constraints

- **Database immutability:** Do NOT modify `V1–V16`. All schema additions go strictly into `V17__guest_checkout_and_cod_support.sql`.
- **Spring Modulith & Hexagonal boundaries:** Keep exactly **10** modules in `ArchitectureTest`. Phone normalization helper belongs in `com.dipxinh.shared` (or `booking.api`) so `booking`, `sales`, and `operations` share one canonical normalizer.
- **Anti-Abuse & Privacy for Public Endpoints:**
  - Public order lookup (`POST /v1/storefront/shops/{slug}/orders/track`) MUST require **both** `publicCode` AND matching normalized `customerPhone` (OR a valid 32-byte `trackingToken`) and MUST return generic `404 ORDER_NOT_FOUND` on mismatch (never revealing whether a code exists for another phone).
  - Guest checkout endpoints MUST enforce IP rate-limiting (`10 req / 10 min`) AND phone concurrency cap (**max 2 active `PENDING_PAYMENT` orders** per `(shopId, normalizedPhone)` across rental/sale respectively) returning `429 TOO_MANY_PENDING_ORDERS`.
  - Storefront online `BANK_TRANSFER` checkout MUST fail cleanly with `400 SHOP_BANK_NOT_CONFIGURED` if shop `bankAccountInfo` lacks `bankName` or `accountNumber` (COD sales remain allowed without bank info).
- **Backward Compatibility:** Logged-in customers continue to work seamlessly on Storefront and `/account/orders`; when a guest later logs in with a matching phone/email, `GET /v1/me/rental-orders` and `GET /v1/me/sale-orders` remain cleanly scoped to their linked profiles.

## Review Focus

1. **Guest vs Authenticated Checkout Parity:** Both an unauthenticated guest AND an authenticated customer MUST be able to complete Sale checkout (`BANK_TRANSFER` or `COD`) and Rental checkout (1 or multiple variants in one order), with guest orders returning a `trackingToken` and logged-in orders appearing immediately in `/account/orders`.
2. **Public Order Privacy & Self-Service Isolation:** Calling public track / report-transfer / self-cancel with a valid `publicCode` but wrong `customerPhone` MUST return `404` and mutate nothing; self-cancel on a `CONFIRMED`/`PAID` order MUST return `409` (only `PENDING_PAYMENT` is self-cancellable).
3. **Anti-Spam Hold Cap:** A guest using the same phone number (even formatted differently: `0909 123 456` vs `0909123456` vs `+84909123456`) attempting a 3rd simultaneous `PENDING_PAYMENT` rental/sale order at the same shop MUST receive `429 TOO_MANY_PENDING_ORDERS` without locking stock.
4. **COD Sale Lifecycle Integrity:** A `COD` storefront sale order MUST deduct/reserve stock cleanly, NOT expire after 30 minutes waiting for bank transfer, allow staff to confirm payment in `CASH` upon delivery (`PAID` → `COMPLETED`), and allow customer self-cancel while unconfirmed if still pending.
5. **Unconfigured Bank Guard & Sale Stock Visibility:** A shop with empty `bankAccountInfo` MUST block `BANK_TRANSFER` online checkout (`400 SHOP_BANK_NOT_CONFIGURED`), and Storefront product detail MUST show live `saleAvailableQuantity` so out-of-stock items cannot be added to cart.

---

## File Structure Overview

### Database
- **Create:** `backend/src/main/resources/db/migration/V17__guest_checkout_and_cod_support.sql` — Add `tracking_token_hash char(64)` to `rental_orders` & `sale_orders`; add `normalized_phone varchar(32)` + index on `customer_profiles(shop_id, normalized_phone)`; expand `sale_orders.payment_method` CHECK to `('CASH', 'BANK_TRANSFER', 'COD')`; backfill `normalized_phone`.

### Backend (`backend/src/main/`)
- **Create:** `java/com/dipxinh/shared/util/PhoneNormalizer.java` — Canonical Vietnamese phone normalizer (`+84...` → `0...`, strips spaces/dashes/dots) + format validator (`^0[0-9]{8,10}$`).
- **Modify:** `java/com/dipxinh/identity/internal/security/SecurityConfig.java` — Permit guest `POST` on `/v1/storefront/shops/*/rental-orders`, `/v1/storefront/shops/*/sale-orders/checkout`, `/v1/storefront/shops/*/orders/track`, `/v1/storefront/shops/*/orders/*/report-transfer`, `/v1/storefront/shops/*/orders/*/cancel`, and `GET /v1/storefront/shops/*/products/*/sale-availability` (or embed stock in storefront product detail).
- **Modify:** `java/com/dipxinh/booking/internal/application/service/DefaultCustomerDirectoryApi.java` & `RentalBookingService.java` — Unify customer lookup via `CustomerDirectoryApi` using `normalized_phone`; support nullable `userId` in storefront rental checkout; auto-link walk-in/guest `customer_profiles` (`user_id IS NULL`) when a logged-in user checks out with the same `normalized_phone`; enforce IP rate limit + max 2 pending orders per phone; generate `trackingToken` (store SHA-256 hash in `tracking_token_hash`); add `shopName` & `shopSlug` to `RentalOrderResponse`; add guest & authenticated `cancelPendingOrder` + public `trackOrder` / `reportTransferByGuest`.
- **Modify:** `java/com/dipxinh/booking/internal/presentation/StorefrontRentalOrderController.java` & `CustomerRentalOrderController.java` — Make `@AuthenticationPrincipal` optional on storefront create; add `POST /v1/me/rental-orders/{orderId}/cancel`.
- **Modify:** `java/com/dipxinh/sales/internal/application/service/SaleOrderService.java` & `SaleHoldExpirationService.java` — Support nullable `userId` on storefront checkout; support `paymentMethod` (`BANK_TRANSFER` | `COD`, default `BANK_TRANSFER`, COD skips 30m hold expiry and notifies shop for confirmation/shipping); enforce bank config check for `BANK_TRANSFER`; enforce IP + phone pending cap; add `trackingToken`, public track/report-transfer/cancel, and authenticated `POST /v1/me/sale-orders/{orderId}/cancel`.
- **Modify:** `java/com/dipxinh/sales/internal/presentation/StorefrontSaleOrderController.java` & `CustomerSaleOrderController.java` — Optional `@AuthenticationPrincipal` on checkout; add public `/v1/storefront/shops/{slug}/sale-orders/{track,{publicCode}/report-transfer,{publicCode}/cancel}` and authenticated `POST /v1/me/sale-orders/{orderId}/cancel` (split cleanly from `StorefrontRentalOrderController`'s `/rental-orders/...` endpoints to preserve Spring Modulith independence with zero cross-module coupling).
- **Modify:** `java/com/dipxinh/catalog/internal/application/service/ProductService.java` & `StorefrontCatalogController.java` (or `StorefrontAvailabilityController.java`) — Expose live `saleAvailableQuantity` per variant on storefront product detail / availability so FE knows sale stock upfront; also support `mode=RENT` alias alongside `RENTAL`.
- **Modify:** `java/com/dipxinh/identity/internal/web/dto/StorefrontShopResponse.java` & `ShopController.java` — Expose `bankConfigured` boolean (derived from `bankAccountInfo`) and contact info (`phone`, `address`, `description` parsed from `storefrontTheme`).
- **Test:** `backend/src/test/java/com/dipxinh/Part2GuestCheckoutIntegrationTest.java` & update `FlywayMigrationTest.java` to expect 17 migrations.

### Frontend (`frontend/src/`)
- **Create:** `domains/rental/rentalCart.store.ts` — Per-shop multi-item Rental Cart (`localStorage` keyed by `shopSlug`, storing `{ variantId, productId, title, sizeLabel, colorLabel, imageUrl, pickupAt, returnDueAt, quantity, unitEstimate }`).
- **Create:** `features/storefront/cart-rental/RentalCartDrawer.tsx` — Slide-over Rental Cart drawer allowing customers to combine multiple garments into ONE rental order (enforcing consistent or per-order rental dates).
- **Create:** `features/storefront/order-tracking/PublicOrderTrackingPage.tsx` — Public page `/shop/:slug/track` accepting `Mã đơn` (`DXR-...` / `DXS-...`) + `SĐT` (or auto-loading from `?code=...&token=...`), displaying full status, bank transfer instructions + Copy button + countdown, `"Tôi Đã Chuyển Khoản"`, and `"Hủy đơn"` when `PENDING_PAYMENT`.
- **Modify:** `features/storefront/checkout/RentCheckoutPage.tsx` — Remove forced `/login` redirect; allow guest checkout with required `Họ tên`, `SĐT`, optional `Email`, mandatory checkbox *"Tôi đồng ý chính sách thuê, cọc thế chân và phí trả trễ"*; support multi-item submission from `rentalCart.store`; show post-checkout tracking link + optional *"Tạo tài khoản"* prompt; support `returnMethod` (`IN_STORE` | `LOCAL_COLLECTION`); disable `"Tôi đã chuyển khoản"` when countdown reaches `0`.
- **Modify:** `features/storefront/cart-sales/SaleCheckoutPage.tsx` — Remove login wall; allow guest checkout; add Payment Method selector (`Chuyển khoản ngân hàng` vs `Thanh toán khi nhận hàng - COD`); preview `shippingFee` and exact `totalAmount` before submit; add Copy button for bank account; switch idempotency key to UUID `generateIdempotencyKey()`; display tracking link + optional account prompt after submit.
- **Modify:** `features/storefront/catalog/RentVsBuyPanel.tsx` & `ProductListPage.tsx` — Display live `saleAvailableQuantity` badge & cap quantity stepper for Buy mode; add *"Thêm vào giỏ thuê"* button alongside *"Thuê ngay"*; fix duplicate `useEffect` resetting `?category=` on `ProductListPage`; fix `mode: 'RENTAL'` in `catalog.api.ts`.
- **Modify:** `features/storefront/customer-orders/CustomerOrdersPage.tsx` — Display bank info, Copy button, transfer code, `holdExpiresAt` countdown, and `"Hủy đơn"` button on `PENDING_PAYMENT` Sale AND Rental orders; display `shopName` link, `rentalAmount`, `advanceRequired`, `depositRequired` on Rental cards.
- **Modify:** `app/layouts/StorefrontLayout.tsx` & `app/router/storefront.routes.tsx` — Wire `"Tra cứu đơn"` to `/shop/:slug/track` (public!), add Rental Cart icon/drawer alongside Sale Cart, add Login/Account/Logout menu in Storefront header, add link to `/shop/:slug/about`.
- **Modify:** `features/dashboard/settings/ShopSettingsPage.tsx` & `features/dashboard/customers-staff/CreateShopDialog.tsx` — Add `phone`, `address`, `description` inputs saved into `storefrontTheme` so Storefront footer/about/fitting always show real shop contact details; forward them on shop creation too.

---

## Tasks

### Task 1: Database Migration `V17` & Shared `PhoneNormalizer`

**Files:**
- Create: `backend/src/main/resources/db/migration/V17__guest_checkout_and_cod_support.sql`
- Create: `backend/src/main/java/com/dipxinh/shared/util/PhoneNormalizer.java`
- Modify: `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`

**Interfaces:**
- Produces: `PhoneNormalizer.normalize(String raw)` → normalized digits (`0xxxxxxxxx`), `PhoneNormalizer.isValidVnPhone(String normalized)` → `boolean`.

- [ ] **Step 1: Write `V17__guest_checkout_and_cod_support.sql`**
  - `ALTER TABLE rental_orders ADD COLUMN tracking_token_hash char(64);`
  - `ALTER TABLE sale_orders ADD COLUMN tracking_token_hash char(64);`
  - Drop existing `sale_orders_payment_method_check` (via `DO $$` lookup on `pg_constraint` for `payment_method`) and add `CHECK (payment_method IN ('CASH', 'BANK_TRANSFER', 'COD'))`.
  - `ALTER TABLE customer_profiles ADD COLUMN normalized_phone varchar(32);`
  - Backfill `normalized_phone = regexp_replace(regexp_replace(coalesce(contact_phone, ''), '[^0-9+]', '', 'g'), '^\+84', '0')` and add index `ix_customer_profiles_shop_norm_phone ON customer_profiles(shop_id, normalized_phone)`.
- [ ] **Step 2: Implement `PhoneNormalizer.java` in `com.dipxinh.shared.util`**
  Normalize whitespace/punctuation, convert leading `+84` or `84` (when 11 digits) to `0`, validate 9–11 digits starting with `0`.
- [ ] **Step 3: Update `FlywayMigrationTest` to expect 17 migrations and run**
  Run: `cd backend && ./mvnw test -Dtest=FlywayMigrationTest,ArchitectureTest`
  Expected: PASS.

---

### Task 2: Backend — Guest Rental Checkout, Public Tracking, Self-Cancel & Anti-Spam Guard

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/security/SecurityConfig.java:60-75`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/DefaultCustomerDirectoryApi.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalBookingService.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/dto/RentalOrderResponse.java` & `CreateStorefrontRentalOrderRequest.java`
- Modify: `backend/src/main/java/com/dipxinh/booking/internal/presentation/StorefrontRentalOrderController.java` & `CustomerRentalOrderController.java`
- Test: `backend/src/test/java/com/dipxinh/Part2GuestCheckoutIntegrationTest.java`

**Interfaces:**
- Produces:
  - `POST /v1/storefront/shops/{slug}/rental-orders` (permitAll; optional JWT) → `RentalOrderResponse` (now includes `shopName`, `shopSlug`, and one-time `trackingToken` on creation).
  - `POST /v1/storefront/shops/{slug}/rental-orders/track` (`{ publicCode, customerPhone?, trackingToken? }`) → `RentalOrderResponse` (masked/customer-safe).
  - `POST /v1/storefront/shops/{slug}/rental-orders/{publicCode}/report-transfer` (`{ customerPhone?, trackingToken?, transferProofRef? }`) → `RentalOrderResponse`.
  - `POST /v1/storefront/shops/{slug}/rental-orders/{publicCode}/cancel` (`{ customerPhone?, trackingToken?, reason? }`) → `RentalOrderResponse` (`PENDING_PAYMENT` only).
  - `POST /v1/me/rental-orders/{orderId}/cancel` (authenticated) → `RentalOrderResponse` (`PENDING_PAYMENT` only).

- [ ] **Step 1: Unify `CustomerDirectoryApi` phone normalization & guest-to-user auto-linking**
  - Delegate `RentalBookingService`'s duplicate customer upsert logic to `CustomerDirectoryApi`.
  - Add `findOrCreateGuestCustomer(shopId, name, phone, email)` using `normalized_phone`.
  - In `findOrCreateStorefrontCustomer(shopId, userId, ...)`: if no row by `userId`, check for an unlinked row `(shop_id, normalized_phone, user_id IS NULL)` and link `user_id` instead of creating a duplicate profile.
- [ ] **Step 2: Implement guest rental checkout, anti-spam cap, bank check, tracking & self-cancel**
  - Open `permitAll()` in `SecurityConfig` for the 4 storefront rental guest endpoints.
  - Validate `@Email` (when non-blank) and `PhoneNormalizer.isValidVnPhone` on `CreateStorefrontRentalOrderRequest`; require `acceptedTerms == true` (default `true` for backward compatibility if omitted by existing API tests, or enforce on storefront form).
  - Reject with `400 SHOP_BANK_NOT_CONFIGURED` if shop `bankAccountInfo` has blank `bankName` or `accountNumber`.
  - Enforce IP rate-limit (`10/10m`) and max `2` active `PENDING_PAYMENT` rental orders per `(shopId, normalizedPhone)` (`429 TOO_MANY_PENDING_ORDERS`).
  - Generate random 32-byte URL-safe `trackingToken`, persist SHA-256 hash in `tracking_token_hash`, return raw `trackingToken` on creation and include tracking link `${publicUrl}/shop/${slug}/track?code=${publicCode}&token=${trackingToken}` in confirmation email.
  - Implement public `track`, `report-transfer`, and `cancelPendingOrder` (validating either `trackingToken` hash OR normalized `customerPhone` match; returning `404` on mismatch and `409` if status != `PENDING_PAYMENT`).
- [ ] **Step 3: Write integration tests for guest rental checkout, privacy & spam cap**
  Run: `cd backend && ./mvnw test -Dtest=Part2GuestCheckoutIntegrationTest`
  Expected: PASS.

---

### Task 3: Backend — Guest Sale Checkout, COD Payment Method, Public Tracking & Sale Stock Visibility

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/security/SecurityConfig.java:60-75`
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/application/service/SaleOrderService.java` & `SaleHoldExpirationService.java`
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/application/dto/StorefrontSaleCheckoutRequest.java` & `SaleOrderResponse.java`
- Modify: `backend/src/main/java/com/dipxinh/sales/internal/presentation/StorefrontSaleOrderController.java` & `CustomerSaleOrderController.java`
- Modify: `backend/src/main/java/com/dipxinh/catalog/internal/application/service/ProductService.java` & `backend/src/main/java/com/dipxinh/inventory/internal/presentation/StorefrontAvailabilityController.java`
- Modify: `backend/src/main/java/com/dipxinh/identity/internal/web/dto/StorefrontShopResponse.java` & `ShopController.java`

**Interfaces:**
- Produces:
  - `POST /v1/storefront/shops/{slug}/sale-orders/checkout` (permitAll; optional JWT; accepts `paymentMethod: "BANK_TRANSFER" | "COD"`) → `SaleOrderResponse` (with `trackingToken`).
  - `POST /v1/storefront/shops/{slug}/sale-orders/track`, `.../report-transfer`, `.../cancel` (public via `publicCode` + `customerPhone`/`trackingToken`).
  - `POST /v1/me/sale-orders/{orderId}/cancel` (authenticated, `PENDING_PAYMENT` only).
  - `GET /v1/storefront/shops/{slug}/products/{productId}/sale-availability` → `{ variants: [{ variantId, availableQuantity, inStock }] }`.
  - Extended `StorefrontShopResponse` with `boolean bankConfigured`.

- [ ] **Step 1: Add COD support, guest checkout, anti-spam cap & public sale tracking**
  - Add optional `paymentMethod` (`BANK_TRANSFER` | `COD`, default `BANK_TRANSFER`) to `StorefrontSaleCheckoutRequest` + validate `@Email` (optional) & `PhoneNormalizer`.
  - If `BANK_TRANSFER`: require configured `bankAccountInfo` (`400 SHOP_BANK_NOT_CONFIGURED`) and set `holdExpiresAt = now + 30m`.
  - If `COD`: allow even without `bankAccountInfo`, set `holdExpiresAt = null` (so `SaleHoldExpirationService` does NOT auto-expire COD orders), reserve `sale_stock`, notify shop staff (`SALE_ORDER_CREATED` with COD badge), and allow staff to confirm cash collection on delivery (`PAID` → `COMPLETED`) or cancel (restocking reserved stock).
  - Enforce IP rate limit (`10/10m`) and max `2` active `PENDING_PAYMENT` sale orders per `(shopId, normalizedPhone)`.
  - Implement public `track`, `report-transfer` (rejected for `COD`), and `cancelPendingOrder` (releases `sale_stock` reservation, allowed only while `PENDING_PAYMENT`).
- [ ] **Step 2: Expose public `sale-availability` & `StorefrontShopResponse.bankConfigured` + fix `mode=RENT` alias**
  - Add `GET /v1/storefront/shops/{slug}/products/{productId}/sale-availability` reading `sale_stock` (`max(0, quantity_on_hand - quantity_reserved)`) for published variants.
  - In `ProductService.java:258`, accept both `"RENT"` and `"RENTAL"` for mode filter.
  - In `ShopController.java`, populate `bankConfigured` from `bankAccountInfo` (`bankName` & `accountNumber` non-blank).
- [ ] **Step 3: Extend `Part2GuestCheckoutIntegrationTest` for Guest Sale, COD, Bank Guard & Sale Availability**
  Run: `cd backend && ./mvnw test -Dtest=Part2GuestCheckoutIntegrationTest,ArchitectureTest`
  Expected: PASS.

---

### Task 4: Frontend — Multi-Item Rental Cart, Live Sale Stock & Storefront Bug Fixes

**Files:**
- Create: `frontend/src/domains/rental/rentalCart.store.ts`
- Create: `frontend/src/features/storefront/cart-rental/RentalCartDrawer.tsx`
- Modify: `frontend/src/domains/catalog/catalog.api.ts` & `catalog.types.ts`
- Modify: `frontend/src/features/storefront/catalog/RentVsBuyPanel.tsx`
- Modify: `frontend/src/features/storefront/catalog/ProductListPage.tsx`
- Modify: `frontend/src/app/layouts/StorefrontLayout.tsx`
- Modify: `frontend/src/features/dashboard/settings/ShopSettingsPage.tsx`
- Modify: `frontend/src/features/dashboard/customers-staff/CreateShopDialog.tsx` & `domains/tenant/shop.api.ts`

**Interfaces:**
- Produces: `rentalCartStore` (`addItem`, `removeItem`, `updateQuantity`, `clearShopCart`, `getItems(shopSlug)`) and `catalogApi.getStorefrontSaleAvailability(shopSlug, productId)`.

- [ ] **Step 1: Build `rentalCart.store.ts` & `RentalCartDrawer.tsx`**
  - Store rental cart items per `shopSlug` in `localStorage` (`dx_rental_cart_v1`).
  - Enforce shared `pickupAt` / `returnDueAt` per shop cart (if user adds an item with a different date range, prompt clearly to update dates or replace cart so 1 rental order has clean pickup/return dates).
  - Mount `RentalCartDrawer` in `StorefrontLayout` next to `SaleCartDrawer` with item badge count.
- [ ] **Step 2: Wire live sale stock, `RentalCart`, and fix Storefront catalog/layout bugs**
  - `RentVsBuyPanel.tsx`: fetch `getStorefrontSaleAvailability(shop.slug, product.id)` when Buy tab is active; show `"Còn X sản phẩm"` or `"Hết hàng"` badge; disable Add-to-Cart/Buy-Now when `availableQuantity === 0` and cap quantity at `availableQuantity`. On Rent tab, provide both *"Thuê ngay"* and *"Thêm vào giỏ thuê"*.
  - `ProductListPage.tsx`: remove the 2 duplicate `useEffect` blocks resetting `categoryId` to `'ALL'` so `?category=` deep-links work properly.
  - `catalog.api.ts`: change `mode` type/value to `'RENTAL' | 'SALE'`.
  - `StorefrontLayout.tsx`: point `"Tra cứu đơn"` to `/shop/${shop.slug}/track`; add Account/Login/Logout menu in desktop header & mobile drawer; add `"Giới thiệu"` nav/footer link to `/shop/${shop.slug}/about`.
- [ ] **Step 3: Add Shop Contact Info (`phone`, `address`, `description`) in Settings & Shop Creation**
  - Add inputs for Số điện thoại hotline, Địa chỉ cửa hàng, Mô tả ngắn in `ShopSettingsPage.tsx` and serialize them inside `storefrontTheme` JSON.
  - Update `CreateShopDialog.tsx` so after `shopApi.createShop()` succeeds, if user filled `phone`/`address`/`description`/`accentColor`, immediately call `shopApi.updateSettings()` to persist them instead of silently discarding them.

---

### Task 5: Frontend — Guest Checkout (Rent & Buy + COD), Public Order Tracking & `/account/orders` Upgrade

**Files:**
- Create: `frontend/src/features/storefront/order-tracking/PublicOrderTrackingPage.tsx`
- Modify: `frontend/src/domains/rental/booking.api.ts` & `rental.types.ts`
- Modify: `frontend/src/domains/sales/sales.api.ts` & `sales.types.ts`
- Modify: `frontend/src/features/storefront/checkout/RentCheckoutPage.tsx`
- Modify: `frontend/src/features/storefront/cart-sales/SaleCheckoutPage.tsx`
- Modify: `frontend/src/features/storefront/customer-orders/CustomerOrdersPage.tsx`
- Modify: `frontend/src/app/router/storefront.routes.tsx`

**Interfaces:**
- Produces: Public route `/shop/:slug/track` (`PublicOrderTrackingPage`) supporting both URL params (`?code=...&token=...`) and manual lookup form (`Mã đơn + SĐT`).

- [ ] **Step 1: Add guest tracking, report-transfer & self-cancel API methods**
  - In `booking.api.ts`: `trackPublicOrder`, `reportPublicTransfer`, `cancelPublicOrder`, `cancelMyOrder`.
  - In `sales.api.ts`: `trackPublicOrder`, `reportPublicTransfer`, `cancelPublicOrder`, `cancelMyOrder`; extend `StorefrontSaleCheckoutPayload` with `paymentMethod: 'BANK_TRANSFER' | 'COD'`.
- [ ] **Step 2: Upgrade `RentCheckoutPage.tsx` & `SaleCheckoutPage.tsx` for Hybrid Guest Checkout**
  - Remove forced `/login` redirects; prefill name/email when `isAuthenticated` is true, or show a subtle optional banner *"Đã có tài khoản? Đăng nhập để tự điền thông tin"*.
  - `RentCheckoutPage.tsx`: support multi-item list from `rentalCartStore` (falling back to single-item draft); add `returnMethod` selector (`Trả tại cửa hàng` / `Hẹn thu hồi tận nơi`); add mandatory checkbox agreeing to rental/deposit/late-fee terms; block submit with friendly message if `!shop.bankConfigured`; disable `"Tôi đã chuyển khoản"` when countdown hits `0`; show shareable/bookmarkable tracking link + optional *"Tạo tài khoản"* card after order creation.
  - `SaleCheckoutPage.tsx`: add Payment Method selector (`Chuyển khoản ngân hàng` — disabled with hint if `!shop.bankConfigured` — vs `Thanh toán khi nhận hàng - COD`); display exact `shippingFee` & `totalAmount` preview before submit; use UUID `generateIdempotencyKey()`; add Copy buttons for STK & transfer content; show tracking link + optional account creation card after submit.
- [ ] **Step 3: Build `PublicOrderTrackingPage.tsx` & upgrade `CustomerOrdersPage.tsx`**
  - `PublicOrderTrackingPage.tsx`: auto-detect rental (`DXR-`) vs sale (`DXS-`) from `publicCode` prefix; display full status timeline, items, amounts, bank transfer details + Copy buttons + countdown (for `BANK_TRANSFER` pending), `"Tôi Đã Chuyển Khoản"`, and `"Hủy đơn"` (with `ConfirmDialog`) while `PENDING_PAYMENT`.
  - `CustomerOrdersPage.tsx`: render full bank transfer details + Copy + countdown + `"Hủy đơn"` on both Rental & Sale `PENDING_PAYMENT` cards; display `shopName` link + `rentalAmount`/`advanceRequired`/`depositRequired` breakdown on Rental cards.
  - Register `/shop/:slug/track` in `storefront.routes.tsx`.
- [ ] **Step 4: Run FE typecheck & build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS with 0 errors.

---

### Task 6: Full Regression Verification & Memory Update

**Files:**
- Test: `backend/src/test/java/com/dipxinh/Part2GuestCheckoutIntegrationTest.java`
- Modify: `.agents/memory/PROJECT_STATE.md` (at implementation completion time)

- [ ] **Step 1: Run full Backend test suite**
  Run: `cd backend && ./mvnw test`
  Expected: All tests pass including `FlywayMigrationTest` (17 migrations), `ArchitectureTest`, `DipXinhCriticalInvariantsTest`, and `Part2GuestCheckoutIntegrationTest`.
- [ ] **Step 2: Run Frontend typecheck & production build**
  Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`
  Expected: PASS with 0 errors.
- [ ] **Step 3: Update `.agents/memory/PROJECT_STATE.md`**
  Update Living Business Rules & Changelog with Hybrid Guest Checkout, Public Order Tracking, COD, Rental Cart, and verified test counts.
