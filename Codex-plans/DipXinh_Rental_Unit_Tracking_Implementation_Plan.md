# DịpXinh — Rental Unit-Level Tracking Implementation Plan (Hướng 2)

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (recommended) or `superpowers:executing-plans` to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Nâng cấp kho cho thuê từ quản lý số lượng thuần túy (`rental_stock`) sang **quản lý chi tiết từng chiếc vật lý (`rental_units`)** — biết chính xác chiếc nào đang `Sẵn sàng`, `Đang cho thuê`, `Đang giặt ủi (+24h)`, `Đang sửa đồ`, `Bảo trì` và lịch trống theo từng ngày của từng chiếc — mà vẫn giữ nguyên luồng đặt hàng online mượt mà theo Size/Màu trên Storefront.

**Architecture:** Tái kích hoạt bảng `rental_units` (đã có sẵn trong `V4__catalog_inventory.sql`) kết hợp bảng gán mới `rental_order_unit_assignments` (`V16__rental_unit_assignments.sql`). Giữ `rental_stock(quantity_total, quantity_maintenance)` làm bảng tổng hợp đồng bộ tự động từ `rental_units` để bảo toàn thuật toán sweep-line + khóa `FOR UPDATE` chống overbooking trên Storefront và toàn bộ test hiện có. Tuân thủ nghiêm ngặt kiến trúc Spring Modulith 1 chiều (`booking -> inventory.api -> catalog.api -> identity.api -> shared`) ở BE và 5 tầng (`app / domains / features / shared`) ở FE.

**Tech Stack:** Java 21, Spring Boot (Spring Modulith), Spring Data JPA + JDBC, PostgreSQL 17, Flyway (`V16`), React 19, TypeScript, Tailwind CSS v4.

**Spec / Living Memory:** [.agents/memory/PROJECT_STATE.md](../.agents/memory/PROJECT_STATE.md)

---

## Global Constraints

- **DB Invariant:** Tuyệt đối **không sửa** các migration `V1–V15`; mọi thay đổi schema mới viết trong `V16__rental_unit_assignments.sql` (kèm backfill idempotent từ `rental_stock`).
- **Module Boundaries:** `booking` chỉ giao tiếp với `inventory` qua `inventory.api` (`RentalStockApi`); không import internal classes giữa các module (verify bằng `ArchitectureTest`).
- **Storefront UX:** Khách đặt online **chỉ chọn Size/Màu + Số lượng + Ngày nhận/trả**, không bắt chọn mã chiếc vật lý; việc gán đích danh từng chiếc diễn ra ở bước **Giao đồ tại quầy (`CONFIRMED → IN_PROGRESS`)**.
- **Zero Extra Dependencies (FE):** Không cài thêm thư viện ngoài vào `frontend/package.json`.
- **Backward Compatibility:** Các endpoint/test cũ (`createStorefrontOrder`, `createWalkInOrder`, `handover` không truyền `unitAssignments`, `returnAndSettle` không truyền `unitOutcomes`) phải tiếp tục chạy bình thường nhờ cơ chế auto-pick FIFO các chiếc `READY`.

## Review Focus

1. **Double-assignment đồng thời khi giao đồ:** Hai nhân viên cùng bấm Giao đồ cho 2 đơn khác nhau với cùng 1 `rentalUnitId` → phải khóa `SELECT ... FOR UPDATE` trên `rental_units`, kiểm tra `physical_condition = 'READY'` và chưa có assignment `released_at IS NULL`, trả `409 UNIT_NOT_AVAILABLE` cho request thứ 2.
2. **Đổi trạng thái / Retire chiếc đang cho thuê (`OUT`):** Chủ shop cố đưa chiếc đang `OUT` vào `MAINTENANCE` hoặc `is_retired = true` → từ chối `409 UNIT_CURRENTLY_RENTED` cho đến khi đơn được trả đồ.
3. **Backfill dữ liệu cũ ở `V16`:** Mọi dòng `rental_stock` có sẵn trước `V16` (`quantity_total = N, quantity_maintenance = M`) phải tự sinh đủ `N` chiếc `rental_units` (`<SKU>-01..N`, `M` chiếc đầu là `MAINTENANCE`, còn lại `READY`) để không lệch số đếm.
4. **Đồng bộ 2 chiều `rental_units` ↔ `rental_stock`:** Mọi thao tác thêm chiếc, đổi trạng thái (`MAINTENANCE`/`ALTERATION`/`OUT_OF_SERVICE`), retire chiếc, hoặc gọi `adjustRentalStock` đều phải đồng bộ `quantity_total` và `quantity_maintenance` trong cùng transaction.
5. **Giao/Trả nhiều chiếc trên 1 dòng đơn hàng (`quantity > 1`):** Một dòng `RentalOrderItem` thuê 2 chiếc cùng size phải gán đủ 2 `rental_unit_id` phân biệt; khi trả đồ cho phép đánh dấu tình trạng riêng cho từng chiếc (ví dụ chiếc #1 vào `CLEANING`, chiếc #2 hỏng nhẹ vào `MAINTENANCE`).

---

## File Structure Overview

- **DB Migration:**
  - Create: `backend/src/main/resources/db/migration/V16__rental_unit_assignments.sql`
  - Modify: `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`
- **Backend (`inventory` module):**
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/domain/RentalUnitCondition.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/infrastructure/entity/RentalUnitEntity.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/infrastructure/entity/RentalOrderUnitAssignmentEntity.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/infrastructure/repository/SpringDataRentalUnitRepository.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/infrastructure/repository/SpringDataRentalUnitAssignmentRepository.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/RentalUnitService.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/web/dto/RentalUnitResponse.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/web/dto/CreateRentalUnitRequest.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/web/dto/UpdateRentalUnitConditionRequest.java`
  - Create: `backend/src/main/java/com/dipxinh/inventory/internal/web/dto/RentalUnitScheduleResponse.java`
  - Modify: `backend/src/main/java/com/dipxinh/inventory/api/RentalStockApi.java`
  - Modify: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/InventoryService.java`
  - Modify: `backend/src/main/java/com/dipxinh/inventory/internal/application/service/RentalAvailabilityService.java`
  - Modify: `backend/src/main/java/com/dipxinh/inventory/internal/web/InventoryController.java`
  - Modify: `backend/src/main/java/com/dipxinh/inventory/internal/web/StorefrontAvailabilityController.java`
- **Backend (`booking` module):**
  - Modify: `backend/src/main/java/com/dipxinh/booking/internal/web/dto/HandoverRentalOrderRequest.java`
  - Modify: `backend/src/main/java/com/dipxinh/booking/internal/web/dto/ReturnAndSettleRequest.java`
  - Modify: `backend/src/main/java/com/dipxinh/booking/internal/web/dto/RentalOrderResponse.java`
  - Modify: `backend/src/main/java/com/dipxinh/booking/internal/application/service/RentalBookingService.java`
- **Backend Tests:**
  - Create: `backend/src/test/java/com/dipxinh/RentalUnitTrackingIntegrationTest.java`
- **Frontend (`domains/` & `features/`):**
  - Modify: `frontend/src/domains/catalog/catalog.types.ts`
  - Modify: `frontend/src/domains/catalog/inventory.api.ts`
  - Modify: `frontend/src/domains/rental/rental.types.ts`
  - Modify: `frontend/src/domains/rental/rental.mappers.ts`
  - Modify: `frontend/src/domains/rental/booking.api.ts`
  - Create: `frontend/src/features/dashboard/inventory/RentalUnitsDrawer.tsx`
  - Modify: `frontend/src/features/dashboard/inventory/InventoryPage.tsx`
  - Modify: `frontend/src/features/dashboard/schedule/RentalStockCalendarTab.tsx`
  - Modify: `frontend/src/features/dashboard/schedule/SchedulePage.tsx`
  - Modify: `frontend/src/features/dashboard/orders/RentalOrderDetailDrawer.tsx`
  - Modify: `frontend/src/features/storefront/product-detail/RentVsBuyPanel.tsx`

---

### Task 1: Database Migration `V16` & Backfill `rental_units`

**Files:**
- Create: `backend/src/main/resources/db/migration/V16__rental_unit_assignments.sql`
- Modify: `backend/src/test/java/com/dipxinh/FlywayMigrationTest.java`

- [x] **Step 1: Viết `V16__rental_unit_assignments.sql`**
  - Tạo bảng `rental_order_unit_assignments`:
    - `id uuid PRIMARY KEY DEFAULT gen_random_uuid()`
    - `shop_id uuid NOT NULL`
    - `order_id uuid NOT NULL`
    - `order_item_id uuid NOT NULL`
    - `variant_id uuid NOT NULL`
    - `rental_unit_id uuid NOT NULL`
    - `assigned_at timestamptz NOT NULL DEFAULT now()`
    - `assigned_by uuid REFERENCES app_users(id)`
    - `released_at timestamptz`
    - `return_condition varchar(32)` (`READY | CLEANING | ALTERATION | MAINTENANCE | OUT_OF_SERVICE`)
    - `notes text`
    - `FOREIGN KEY (shop_id, order_id) REFERENCES rental_orders(shop_id, id)`
    - `FOREIGN KEY (shop_id, rental_unit_id) REFERENCES rental_units(shop_id, id)`
  - Tạo partial unique index `ux_active_unit_assignment` trên `(shop_id, rental_unit_id) WHERE released_at IS NULL` để Postgres bảo vệ cứng ở tầng DB chống 1 chiếc giao cho 2 đơn cùng lúc.
  - Tạo index `ix_rental_units_shop_variant_active ON rental_units(shop_id, variant_id) WHERE is_retired = false`.
  - Viết block `DO $$ ... END $$;` backfill idempotent: với mỗi dòng `rental_stock` có `quantity_total > 0` mà chưa có đủ dòng trong `rental_units`, tự sinh `unit_code = <variant_sku>-01..N` và `qr_token = 'DXU-' || replace(gen_random_uuid()::text, '-', '')`; gán `M` chiếc đầu ở trạng thái `'MAINTENANCE'`, các chiếc còn lại `'READY'`.
- [x] **Step 2: Cập nhật `FlywayMigrationTest.java`**
  - Tăng số lượng migration kỳ vọng lên `16` và assert bảng `rental_order_unit_assignments` tồn tại.
- [x] **Step 3: Chạy test xác nhận migration**
  - Run: `cd backend && ./mvnw test -Dtest=FlywayMigrationTest`
  - Expected: PASS (1/1).

---

### Task 2: Backend `inventory` — Entities, Repositories, `RentalUnitService` & Unit CRUD APIs

**Files:**
- Create: `RentalUnitCondition.java`, `RentalUnitEntity.java`, `RentalOrderUnitAssignmentEntity.java`, `SpringDataRentalUnitRepository.java`, `SpringDataRentalUnitAssignmentRepository.java`, `RentalUnitService.java`
- Create DTOs: `RentalUnitResponse.java`, `CreateRentalUnitRequest.java`, `UpdateRentalUnitConditionRequest.java`
- Modify: `InventoryService.java`, `InventoryController.java`

- [ ] **Step 1: Tạo Domain Enum & JPA Entities**
  - `RentalUnitCondition`: `READY`, `OUT`, `CLEANING`, `ALTERATION`, `MAINTENANCE`, `OUT_OF_SERVICE` (kèm helper `countsAsMaintenance()` cho `MAINTENANCE`, `ALTERATION`, `OUT_OF_SERVICE`).
  - `RentalUnitEntity` ánh xạ bảng `rental_units` (`@Version` optimistic locking + phương thức query `findAllForUpdate` `PESSIMISTIC_WRITE`).
  - `RentalOrderUnitAssignmentEntity` ánh xạ bảng `rental_order_unit_assignments`.
- [ ] **Step 2: Xây `RentalUnitService` & đồng bộ 2 chiều `rental_stock`**
  - `listUnits(shopId, variantId?, condition?)`: trả danh sách chiếc kèm thông tin đơn hàng hiện tại nếu có assignment `released_at IS NULL`.
  - `createUnits(shopId, variantId, count, customUnitCodePrefix?, condition?)`: tự sinh `unit_code` tiếp theo không trùng (`<SKU>-04`, `<SKU>-05`...), lưu `rental_units`, gọi `syncVariantRentalStock(shopId, variantId)`.
  - `updateCondition(shopId, unitId, targetCondition, actualReadyAt?)`: chặn `409 UNIT_CURRENTLY_RENTED` nếu chiếc đang `OUT` (có assignment mở); cập nhật `physical_condition`, đồng bộ `rental_stock`.
  - `retireUnit(shopId, unitId)`: chặn nếu đang `OUT`; đánh dấu `is_retired = true`, đồng bộ `rental_stock`.
  - `markReadyFromCleaning(shopId, unitId)`: chuyển `CLEANING -> READY`, xóa `actual_ready_at`.
  - Cập nhật `InventoryService.adjustRentalStock`: khi user tăng/giảm tổng hoặc bảo trì qua form cũ, tự động tạo/retire/đổi trạng thái `rental_units` tương ứng để 2 bảng luôn nhất quán.
- [ ] **Step 3: Mở Endpoints trong `InventoryController`**
  - `GET /v1/shops/{shopId}/rental-units?variantId=...&condition=...`
  - `POST /v1/shops/{shopId}/rental-units`
  - `PATCH /v1/shops/{shopId}/rental-units/{unitId}/condition`
  - `POST /v1/shops/{shopId}/rental-units/{unitId}/mark-ready`
  - `DELETE /v1/shops/{shopId}/rental-units/{unitId}`
- [ ] **Step 4: Kiểm tra compile & kiến trúc**
  - Run: `cd backend && ./mvnw test -Dtest=ArchitectureTest`
  - Expected: PASS.

---

### Task 3: Backend `inventory.api` + `booking` — Gán & Trả Đích Danh Từng Chiếc

**Files:**
- Modify: `backend/src/main/java/com/dipxinh/inventory/api/RentalStockApi.java`
- Modify: `RentalAvailabilityService.java` (hoặc `RentalUnitService` implements phần unit trong `RentalStockApi`)
- Modify: `HandoverRentalOrderRequest.java`, `ReturnAndSettleRequest.java`, `RentalOrderResponse.java`, `RentalBookingService.java`

- [ ] **Step 1: Mở rộng `RentalStockApi` (`inventory.api`)**
  - Định nghĩa các record/method công khai qua biên module:
    - `assignUnitsForHandover(UUID shopId, UUID orderId, UUID actorUserId, List<ItemUnitSelection> selections)` → khóa `rental_units` `FOR UPDATE`, kiểm tra nếu `rentalUnitIds` trống thì auto-pick `quantity` chiếc `READY` đầu tiên theo `unitCode ASC`; nếu có truyền `rentalUnitIds` thì validate đúng `variantId`, đúng `quantity`, đang `READY` và không có assignment mở → chuyển `physical_condition = 'OUT'` và tạo `rental_order_unit_assignments`.
    - `releaseUnitsOnReturn(UUID shopId, UUID orderId, Instant readyAt, List<UnitReturnOutcome> outcomes)` → với mỗi assignment đang mở của đơn, set `released_at = now`, `return_condition` (mặc định `CLEANING`), cập nhật `rental_units.physical_condition` & `actual_ready_at`, đồng bộ `rental_stock`.
    - `findAssignedUnitsByOrderIds(UUID shopId, Collection<UUID> orderIds)` → trả map `orderItemId -> List<AssignedUnitSummary>` để `RentalBookingService` gắn vào `RentalOrderResponse`.
- [ ] **Step 2: Cập nhật `RentalBookingService` & DTOs**
  - `HandoverRentalOrderRequest`: thêm optional `List<ItemUnitSelectionDto> unitAssignments`.
  - `ReturnAndSettleRequest`: thêm optional `List<UnitReturnOutcomeDto> unitOutcomes` (cho phép chọn chiếc nào `CLEANING`, chiếc nào `MAINTENANCE` hoặc `ALTERATION`).
  - `RentalOrderResponse.RentalOrderItemResponse`: thêm `List<AssignedUnitDto> assignedUnits` (`unitId`, `unitCode`, `physicalCondition`).
  - Trong `releaseBufferEarly`: ngoài set `bufferReleasedAt`, chuyển các chiếc đang `CLEANING` thuộc đơn đó về `READY`.
- [ ] **Step 3: Compile & chạy lại toàn bộ test hiện có**
  - Run: `cd backend && ./mvnw test`
  - Expected: Toàn bộ test cũ (`ArchitectureTest`, `FlywayMigrationTest`, `DipXinhCriticalInvariantsTest`, `DashboardReportingIntegrationTest`) PASS 100%.

---

### Task 4: Backend — API Lịch Chi Tiết Từng Chiếc & Storefront Daily Breakdown

**Files:**
- Create: `backend/src/main/java/com/dipxinh/inventory/internal/web/dto/RentalUnitScheduleResponse.java`
- Modify: `InventoryController.java`, `RentalUnitService.java`, `StorefrontAvailabilityController.java`, `RentalAvailabilityService.java`

- [ ] **Step 1: Thêm `GET /v1/shops/{shopId}/rental-units/schedule?from=...&to=...`**
  - Trả danh sách từng chiếc (`unitId`, `variantId`, `productTitle`, `sizeLabel`, `colorLabel`, `unitCode`, `physicalCondition`, `actualReadyAt`) kèm:
    - Assignment hiện tại (nếu đang `OUT` → `orderId`, `publicCode`, `customerName`, `pickupAt`, `returnDueAt`).
    - Các ngày/khoảng đang bận trong `[from, to]` (phân loại `OUT`, `CLEANING`, `MAINTENANCE`, `ALTERATION`).
- [ ] **Step 2: Bổ sung tóm tắt lịch trống 14 ngày cho Storefront**
  - Thêm `GET /v1/storefront/shops/{slug}/products/{productId}/rental-calendar?from=...&to=...` trả số chiếc `availableQty`, `rentedQty`, `cleaningQty`, `maintenanceQty` theo từng ngày cho từng biến thể (không lộ PII khách hàng).
- [ ] **Step 3: Compile & verify**
  - Run: `cd backend && ./mvnw -DskipTests compile`
  - Expected: PASS.

---

### Task 5: Backend Integration & Concurrency Tests (`RentalUnitTrackingIntegrationTest`)

**Files:**
- Create: `backend/src/test/java/com/dipxinh/RentalUnitTrackingIntegrationTest.java`

- [ ] **Step 1: Viết bộ test Testcontainers cho Hướng 2**
  - Test 1: Tạo sản phẩm + nhập `quantityTotal = 3` → tự sinh 3 `rental_units` (`-01`, `-02`, `-03`), trạng thái `READY`.
  - Test 2: Chạy đồng thời 2 luồng `handover` cùng gán `unitId` `-01` cho 2 đơn khác nhau → đúng 1 luồng `200 OK`, 1 luồng `409`.
  - Test 3: Trả đồ (`return-and-settle`) với chiếc `-01` sang `CLEANING` và chiếc `-02` sang `MAINTENANCE` → `rental_stock.quantityMaintenance` tự tăng lên `1`; gọi `mark-ready` cho `-01` → về `READY`.
  - Test 4: Cố đổi trạng thái hoặc `DELETE` (retire) chiếc đang `OUT` → trả `409 UNIT_CURRENTLY_RENTED`.
- [ ] **Step 2: Chạy toàn bộ test suite Backend**
  - Run: `cd backend && ./mvnw test`
  - Expected: PASS 100%.

---

### Task 6: Frontend `domains/catalog` + `InventoryPage` — Quản lý Chi tiết Từng Chiếc

**Files:**
- Modify: `frontend/src/domains/catalog/catalog.types.ts`
- Modify: `frontend/src/domains/catalog/inventory.api.ts`
- Create: `frontend/src/features/dashboard/inventory/RentalUnitsDrawer.tsx`
- Modify: `frontend/src/features/dashboard/inventory/InventoryPage.tsx`

- [ ] **Step 1: Mở rộng `domains/catalog` types & API**
  - Thêm `RentalUnitCondition`, `RentalUnitDto`, `RentalUnitScheduleItemDto` và các hàm `listRentalUnits`, `createRentalUnits`, `updateRentalUnitCondition`, `markRentalUnitReady`, `retireRentalUnit`, `getRentalUnitSchedule`.
- [ ] **Step 2: Xây `RentalUnitsDrawer.tsx` & gắn vào `InventoryPage.tsx`**
  - Ở tab **Tồn kho Cho thuê**, mỗi dòng biến thể có nút **Chi tiết từng chiếc (`N` chiếc)** mở `RentalUnitsDrawer`.
  - Trong Drawer: liệt kê từng chiếc (`unitCode`, badge màu theo trạng thái `Sẵn sàng` / `Đang cho thuê` / `Đang giặt ủi` / `Đang sửa đồ` / `Bảo trì`, mã đơn đang giữ nếu đang `OUT`), nút **+ Thêm chiếc**, dropdown/nút đổi trạng thái nhanh (kèm nút 1 chạm **Giặt xong → Sẵn sàng** cho `CLEANING`), và nút cho nghỉ hưu.
- [ ] **Step 3: Verify typecheck & build**
  - Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`

---

### Task 7: Frontend `SchedulePage` — Lịch Trống & Tình Trạng Từng Chiếc

**Files:**
- Modify: `frontend/src/features/dashboard/schedule/RentalStockCalendarTab.tsx`
- Modify: `frontend/src/features/dashboard/schedule/SchedulePage.tsx`

- [ ] **Step 1: Nâng cấp `RentalStockCalendarTab.tsx` hỗ trợ 2 chế độ xem**
  - Thêm `SegmentedControl`: **Theo Biến thể** | **Theo Từng Chiếc**.
  - Ở chế độ **Theo Từng Chiếc**:
    - Mỗi dòng là một chiếc vật lý (`Áo dài Smoke Test · Size S · #01`, `#02`, `#03`) kèm badge trạng thái hiện tại ở cột trái.
    - Mỗi ô ngày hiển thị rõ trạng thái ngày đó: **Trống**, **Đang thuê** (bấm xem thẳng đơn hàng), **Giặt ủi**, hoặc **Bảo trì**.
  - Ở chế độ **Theo Biến thể**: nâng cấp tooltip/label ô ngày hiển thị rõ số chiếc trống và phân rã trạng thái (đang thuê / giặt ủi / bảo trì).
- [ ] **Step 2: Verify typecheck & build**
  - Run: `npm --prefix frontend run typecheck && npm --prefix frontend run build`

---

### Task 8: Frontend `RentalOrderDetailDrawer` & Storefront `RentVsBuyPanel`

**Files:**
- Modify: `frontend/src/domains/rental/rental.types.ts`
- Modify: `frontend/src/domains/rental/rental.mappers.ts`
- Modify: `frontend/src/domains/rental/booking.api.ts`
- Modify: `frontend/src/features/dashboard/orders/RentalOrderDetailDrawer.tsx`
- Modify: `frontend/src/features/storefront/product-detail/RentVsBuyPanel.tsx`

- [ ] **Step 1: Cập nhật `domains/rental` nhận `assignedUnits` & truyền `unitAssignments` / `unitOutcomes`**
- [ ] **Step 2: Nâng cấp `RentalOrderDetailDrawer.tsx`**
  - Khi ở trạng thái `CONFIRMED` (chuẩn bị **Giao đồ**): tải danh sách chiếc `READY` của từng biến thể trong đơn, gợi ý chọn sẵn đủ số lượng và cho phép nhân viên đổi sang chiếc khác (`#01`, `#02`...) trước khi bấm **Xác nhận Giao đồ**.
  - Khi ở trạng thái `IN_PROGRESS`: hiển thị các mã chiếc đang giao; trong khối **Trả đồ & Tất toán**, cho phép chọn tình trạng sau trả của từng chiếc (`Đưa vào giặt ủi 24h` mặc định, hoặc `Đưa đi bảo trì / sửa chữa`).
- [ ] **Step 3: Nâng cấp `RentVsBuyPanel.tsx` (Storefront)**
  - Hiển thị dải lịch 14 ngày tới cho biến thể đang chọn (ngày nào còn trống, ngày nào hết đồ) để khách chọn ngày nhận/trả trực quan hơn.
- [ ] **Step 4: Full Verification Gate**
  - Backend: `cd backend && ./mvnw test` → tất cả tests PASS.
  - Frontend: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
  - Cập nhật `PROJECT_STATE.md` sau khi hoàn tất triển khai.
