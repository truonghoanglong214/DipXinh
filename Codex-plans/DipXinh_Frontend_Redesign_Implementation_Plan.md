# DịpXinh — Kế Hoạch Triển Khai Chi Tiết Redesign Frontend (`RD-01` → `RD-16`)

> **Mục đích tài liệu:** Đây là bản kế hoạch thực thi chi tiết (Execution Playbook) cho toàn bộ quá trình Redesign và Tái cấu trúc Frontend của **DịpXinh**. Mỗi task `RD-xx` đều liệt kê chính xác file cần tạo/sửa/xóa, chữ ký Interface/Props/API, từng bước làm theo dạng checklist (`- [ ]`) và kịch bản kiểm chứng thủ công — đọc qua là có thể bắt tay vào code ngay mà không phải suy đoán.
>
> **Cập nhật lần cuối:** 2026-12-06 | **Trạng thái hiện tại:** **Xong trọn Giai đoạn 1 & 2 (`RD-01` → `RD-06`)** · Đạt mốc bàn giao Phương án A (từ **`RD-07`** trở đi triển khai song hành với từng Phase Backend)
> **Tài liệu nguồn song hành:** [DipXinh_Phased_BE_FE_Implementation_Plan.md](./DipXinh_Phased_BE_FE_Implementation_Plan.md) · [DESIGN_SYSTEM.md](../docs/frontend/DESIGN_SYSTEM.md) · [PROJECT_STATE.md](../.agents/memory/PROJECT_STATE.md)

---

## 1. Mục Tiêu, Kiến Trúc & Chiến Lược Đã Chốt

- **Goal:** Chuẩn hóa toàn bộ Frontend DịpXinh theo phong cách **"Modern Atelier Precision"** và chuyển đổi cuốn chiếu sang **kiến trúc 5 tầng (`app / domains / features / shared / devtools`)** đồng bộ 1–1 với Backend Spring Modulith, tối ưu hóa thao tác tại quầy (Dashboard) và trải nghiệm đặt thuê/mua trên điện thoại (Storefront).
- **Tech Stack hiện hữu (KHÔNG cài thêm package mới):** React 19, TypeScript (strict), Vite 8, Tailwind CSS v4 (`@tailwindcss/vite`), `react-router-dom` v7, `gsap` + `@gsap/react`, `lucide-react`.
- **Chiến lược thực thi (Phương án A — Đã chốt):**
  1. **Làm dứt điểm trước Giai đoạn 1 & 2 (`RD-01 → RD-06`):** Dựng xong 100% Design System, bộ UI Primitives chuẩn web hiện đại, `domains/auth + tenant`, cô lập `devtools/`, tách Lazy Router và khung `ShopDashboardLayout` 6 nhóm.
  2. **Từ Giai đoạn 3 trở đi (`RD-07 → RD-16`):** Triển khai **cuốn chiếu song hành với từng Phase Backend** trong [DipXinh_Phased_BE_FE_Implementation_Plan.md](./DipXinh_Phased_BE_FE_Implementation_Plan.md) qua tầng `domains/*` (dùng fallback `devtools/demo-store.ts` cho endpoint nào BE chưa mở, bật cờ tắt dần tới Phase 10).

---

## 2. Ràng Buộc Toàn Cục (Global Constraints — Áp Dụng Mọi Task)

1. **Zero Extra Dependencies:** Không cài thêm bất kỳ thư viện npm nào (không MUI/AntD/Chakra/Radix, chưa cài `qrcode.react`).
2. **Luật phụ thuộc 1 chiều (5 tầng):**
   - `app/*` → được import `features/*`, `domains/*`, `shared/*` (và `devtools/*` có điều kiện `import.meta.env.DEV`).
   - `features/*` → chỉ được import `domains/*` và `shared/*`. **Cấm import ngang** giữa `features/storefront`, `features/dashboard`, `features/platform`. **Cấm `features/*` import trực tiếp `devtools/demo-store.ts`** (sau khi domain tương ứng đã dựng ở `domains/*`).
   - `domains/*` → chỉ chứa TypeScript thuần (API, types, mappers, status config), được import `shared/http`, `shared/utils` (và tạm fallback `devtools/demo-store` khi `VITE_ENABLE_DEMO_FALLBACK !== 'false'`).
   - `shared/*` → **0% nghiệp vụ DịpXinh**, không import `domains/*`, `features/*`, `devtools/*`.
3. **Quy chuẩn Style & Naming:**
   - **Cấm viết mã màu HEX thô trong JSX** (`bg-[#...]`, `text-[#...]`). Bắt buộc dùng semantic token trong `src/styles/globals.css`.
   - **Typography:** 100% `font-sans` (`Be Vietnam Pro`) + `font-mono` (`JetBrains Mono`) cho Dashboard, Auth, Platform Admin. Chỉ dùng `font-display` (`Playfair Display`) cho tiêu đề lớn của Storefront và Marketing.
   - **Hậu tố file:** Route entry dùng `*Page.tsx` (bỏ hẳn `*View.tsx`), ngăn kéo trượt cạnh dùng `*Drawer.tsx`, hộp thoại dùng `*Modal.tsx` / `*Dialog.tsx`. Mỗi file cố gắng giữ `< 350 dòng`.
4. **Bất biến nghiệp vụ (`1A–8A`) & Chính sách Test Phase 0–10:**
   - Giữ nguyên 100% 8 quy tắc vận hành `1A–8A` (không giản lược hay thay đổi contract vì giao diện).
   - **Không viết automated test mới ở Phase 0–10** (tập trung ở Phase 11); mỗi task đóng bằng `npm --prefix frontend run typecheck && npm --prefix frontend run build` + checklist kiểm chứng thủ công + **bắt buộc cập nhật `.agents/memory/PROJECT_STATE.md`**.
5. **An toàn cho thay đổi đang mở (`Git Hygiene`):**
   - Không ghi đè logic đã sửa dở ở `frontend/src/shared/api/client.ts` và `frontend/src/shared/api/types.ts` cho tới khi bạn commit hoặc di chuyển nguyên vẹn ở `RD-04`.

---

## 3. Review Focus — 5 Nhóm Rủi Ro Dễ Bỏ Sót Nhất (Phải Kiểm Chặn Từng Task)

1. **Top-layer & Bàn phím (`RD-02`, `RD-03`):** Menu tác vụ trong bảng `overflow-x-auto` bị cắt mép nếu dùng `position: absolute`; Modal/Drawer không khóa focus và không trả focus về nút kích hoạt khi đóng bằng `Esc`. → *Chặn tại `RD-02` bằng `<dialog>.showModal()` và `popover="auto"`.*
2. **Rò rỉ ngữ cảnh Tenant & Phân quyền (`RD-01`, `RD-05`, `RD-06`):** Đổi `:slug` shop giữ lại màu hoặc dữ liệu shop cũ; `ROLE_SHOP_MANAGER` bị 403; tài khoản `Staff` thấy nhầm doanh thu tổng hoặc nút duyệt hoàn cọc. → *Chặn tại `RD-01` (`<TenantThemeScope>`), `RD-05` (`ShopRoleGuard`), `RD-06` (menu theo role).*
3. **Chặng Hold 2 bước (`1A`) & Bảo vệ Sổ cái Cọc (`5A`) (`RD-08`, `RD-12`, `RD-15`):** Khách chuyển khoản ngoài giờ bị hủy đơn nhầm; nhân viên duyệt hoàn cọc vượt quá `refundable = verifiedDeposits - appliedCharges - verifiedRefunds - pendingRefundRequests - openIncidentExposure`. → *Chặn bằng UI hiển thị tường minh 2 chặng Hold và khóa cứng nút Hoàn cọc kèm công thức giải trình.*
4. **Tách biệt tuyệt đối Giỏ Mua vs Đặt Thuê & Lỗi lộ đơn (`RD-14`, `RD-16`):** Hiện `StorefrontLayout` đang hiển thị toàn bộ đơn thuê của mọi khách trong "Túi đồ thuê". → *Chặn tại `RD-14` bằng cách xóa đọc `storeState.orders` trên Header và cách ly giỏ hàng theo `shopSlug` + khách hiện tại.*
5. **Phình bundle & Đóng gói Demo lẫn Production (`RD-04`):** Bundle hiện `715 kB` đơn mảnh; thanh giả lập Role đang dính vào `AppHeader` production. → *Chặn tại `RD-04` bằng `React.lazy()` theo 4 cổng và cô lập toàn bộ công cụ giả lập vào `src/devtools/`.*

---

## 4. Bản Đồ Tiến Độ Tổng Quan (`RD-01` → `RD-16`)

| Task | Giai đoạn | Tên ngắn gọn | Song hành BE Phase | Trạng thái |
|---|---|---|---|---|
| **`RD-01`** | GĐ 1 — Nền tảng UI | Design Tokens, Typography, `shared/ui`, `shared/utils`, `<TenantThemeScope>` | Độc lập (làm trước) | **DONE** (2026-12-06) |
| **`RD-02`** | GĐ 1 — Nền tảng UI | Native `<dialog>`, `Drawer`, `PopoverMenu` top-layer, `AuditConfirmDialog` | Độc lập (làm trước) | **DONE** (2026-12-06) |
| **`RD-03`** | GĐ 1 — Nền tảng UI | `DataTable` `@container`, `Tabs`, `SegmentedControl`, `MoneyInput`, `Patterns` | Độc lập (làm trước) | **DONE** (2026-12-06) |
| **`RD-04`** | GĐ 2 — Khung 5 tầng | `shared/http`, cô lập `src/devtools/`, tách Lazy Router theo 4 cổng | Phase 0 / 1 BE | **DONE** (2026-12-06) |
| **`RD-05`** | GĐ 2 — Khung 5 tầng | `domains/auth` + `domains/tenant`, fix `ROLE_SHOP_MANAGER`, Redesign cụm Auth | Phase 1 / 2 BE | **DONE** (2026-12-06) |
| **`RD-06`** | GĐ 2 — Khung 5 tầng | Redesign `ShopDashboardLayout` (6 nhóm Sidebar + Top Command & QR Bar) | Phase 2 BE | **DONE** (2026-12-06) |
| **`RD-07`** | GĐ 3 — Vận hành Đơn | `domains/rental` + `TodayDeskPage` (Bàn làm việc ca trực thực tế) | Phase 5 BE | **NEXT (Phương án A)** |
| **`RD-08`** | GĐ 3 — Vận hành Đơn | `OrdersPage` + `RentalOrderDetailDrawer` (trọn vòng đời `1A/2A/3A`) | Phase 5 BE | Pending |
| **`RD-09`** | GĐ 3 — Vận hành Đơn | `QrFulfilmentStation` (Giao/Trả đa đợt `4A/7A`) + `WalkInPosDrawer` (`6A`) | Phase 5 / 6 BE | Pending |
| **`RD-10`** | GĐ 4 — Kho & Tài chính | `domains/catalog` + `InventoryPage` (Phụ kiện `7A`, in tem QR, `SaleStock`, `ReadinessBoard` `8A`) | Phase 3 BE | Pending |
| **`RD-11`** | GĐ 4 — Kho & Tài chính | `SchedulePage` (`QrTimelineMatrix` `8A` + `FittingCalendarTab` `6A`) | Phase 4 / 6 BE | Pending |
| **`RD-12`** | GĐ 4 — Kho & Tài chính | `domains/finance` + `FinancePage` (Sổ cái cọc, `DISPUTED` `5A`, hoàn cọc 2 bước) | Phase 7 BE | Pending |
| **`RD-13`** | GĐ 4 — Kho & Tài chính | `CustomersPage`, `StaffRolesPage`, `ShopSettingsPage` (`1A–8A`) + xóa `shop-dashboard/` cũ | Phase 2 / 7 BE | Pending |
| **`RD-14`** | GĐ 5 — Storefront | `StorefrontHomePage`, `ProductListPage`, `ProductDetailPage` (`Thuê`/`Mua`) + fix lộ đơn | Phase 3 / 4 BE | Pending |
| **`RD-15`** | GĐ 5 — Storefront | `RentCheckoutPage` (Hold 2 chặng `1A`), `FittingBookingPage` (`6A`), `CustomerOrdersPage` | Phase 5 / 6 / 7 BE | Pending |
| **`RD-16`** | GĐ 6 — Bán & SaaS | `domains/sales`, `SaleCartDrawer`, Đổi size giữ giá (`6A`), Redesign `Marketing` & `Platform` | Phase 2 / 8 / 9 BE | Pending |

---

## 5. Chi Tiết Thực Thi Từng Task (Đọc Là Làm Ngay)

---

### `RD-01` — Design Tokens, Typography, Làm phẳng `shared/ui` & `<TenantThemeScope>` `[DONE — 2026-12-06]`

- **Đã hoàn thành:**
  - Chuẩn hóa `frontend/index.html` (+`JetBrains Mono`), `frontend/src/styles/globals.css` (bộ màu **Modern Atelier Precision**, 3 mức bóng đổ, `dx-*` animations, bỏ `.dashboard-shell .shadow-*`).
  - Tạo `frontend/src/shared/utils/{cn,contrast,currency,datetime,index}.ts` và `frontend/src/shared/ui/*` (19 primitives + `TenantThemeScope.tsx` không mutating `:root`), giữ shim re-export `frontend/src/shared/components/ui/index.ts`.
  - Gắn `<TenantThemeScope>` tại `StorefrontLayout.tsx` & `main.tsx`, bỏ wrapper trùng tại `App.tsx`, sửa token lỗi ở `ServerErrorPage.tsx` / `AccessDeniedPage.tsx` / `AppHeader.tsx`, bỏ `font-serif` trên các view Dashboard.
- **Kết quả kiểm chứng:** `npm --prefix frontend run typecheck && npm --prefix frontend run build` pass (0 lỗi, 545ms).

---

### `RD-02` — Nâng Cấp Overlay Primitives (`Dialog`, `ConfirmDialog`, `Drawer`, `PopoverMenu`, `AuditConfirmDialog`) `[DONE — 2026-12-06]`

- **Phụ thuộc:** `RD-01` | **Song hành BE:** Độc lập (GĐ 1 — làm ngay)
- **Mục tiêu:** Thay toàn bộ overlay giả bằng chuẩn HTML hiện đại (`<dialog>` native + `showModal()`, `popover="auto"` top-layer), bổ sung `Drawer` trượt cạnh/đáy cho trung tâm xử lý đơn, và `AuditConfirmDialog` bắt buộc nhập lý do cho mọi thao tác nhạy cảm (`CANCEL_NO_SHOW`, `WAIVE`, `DEPOSIT_OVERRIDE`, điều chỉnh tồn kho).

**Files:**
- Sửa:
  - `frontend/src/shared/ui/Dialog.tsx` — nâng cấp lên `<dialog>` native với `showModal()` / `close()`.
  - `frontend/src/shared/ui/ConfirmDialog.tsx` — nối với `Dialog` native, thêm quản lý focus mặc định an toàn (focus nút Hủy với `variant="danger"`).
  - `frontend/src/shared/ui/DropdownMenu.tsx` — chuyển sang gọi/bọc `PopoverMenu` top-layer (xóa lỗi a11y lồng `<Button>` bên trong `<div role="button">`).
  - `frontend/src/shared/ui/index.ts` — export `Drawer`, `PopoverMenu` và toàn bộ types mới.
  - `frontend/src/styles/globals.css` — bổ sung style gọn cho `dialog.dx-dialog`, `dialog.dx-drawer`, và `[popover].dx-popover`.
- Tạo mới:
  - `frontend/src/shared/ui/Drawer.tsx` — ngăn kéo trượt dùng `<dialog>.showModal()` (desktop trượt cạnh phải/trái, mobile tự chuyển bottom-sheet hoặc full-height theo prop `mobilePlacement`).
  - `frontend/src/shared/ui/PopoverMenu.tsx` — menu tác vụ dùng HTML Popover API (`popover="auto"`) + tính tọa độ viewport (`getBoundingClientRect` tự lật lên trên / sang trái nếu sát mép, không bao giờ bị cắt bởi `overflow-x-auto` của bảng).
  - `frontend/src/shared/patterns/AuditConfirmDialog.tsx` — hộp thoại xác nhận hành động có kiểm toán (bắt buộc nhập `reason` tối thiểu `minLength` ký tự, hỗ trợ chọn nhanh chip lý do gợi ý, tùy chọn ô checkbox xác nhận thêm).
  - `frontend/src/shared/patterns/index.ts` — barrel export tầng `shared/patterns`.

**Interfaces:**
- **Consumes:** `Button`, `Textarea`, `Label`, `FormField` từ `@/shared/ui`; `cn` từ `@/shared/utils`.
- **Produces:**
  - `DialogProps`: giữ 100% props cũ (`isOpen`, `onClose`, `title`, `description`, `children`, `footer`, `maxWidth`, `className`) + thêm `closeOnBackdropClick?: boolean` (default `true`), `initialFocusRef?: React.RefObject<HTMLElement | null>`.
  - `DrawerProps`: `{ isOpen: boolean; onClose: () => void; title?: React.ReactNode; description?: React.ReactNode; headerExtra?: React.ReactNode; children: React.ReactNode; footer?: React.ReactNode; side?: 'right' | 'left'; size?: 'sm' | 'md' | 'lg' | 'xl'; mobileSheet?: boolean; className?: string; }` (kích thước `sm: 380px`, `md: 480px`, `lg: 580px`, `xl: 720px`).
  - `PopoverMenuProps`: `{ trigger: React.ReactElement | ((props: { open: boolean; toggle: () => void; ref: React.Ref<HTMLButtonElement> }) => React.ReactNode); items: DropdownMenuItem[]; align?: 'left' | 'right'; label?: string; className?: string; }`.
  - `AuditConfirmDialogProps`: `{ isOpen: boolean; onClose: () => void; onConfirm: (payload: { reason: string }) => void | Promise<void>; title: string; description: string; reasonLabel?: string; reasonPlaceholder?: string; presetReasons?: string[]; minReasonLength?: number; confirmLabel?: string; variant?: 'danger' | 'warning' | 'primary'; isLoading?: boolean; }`.

**Checklist từng bước:**
- [x] **Bước 1:** Cập nhật `frontend/src/styles/globals.css`: thêm class `.dx-dialog`, `.dx-drawer`, `.dx-popover` (reset `margin: 0; border: 0; padding: 0; background: transparent; max-width: none; max-height: none;` cho `<dialog>` và `::backdrop`).
- [x] **Bước 2:** Viết lại `frontend/src/shared/ui/Dialog.tsx` bằng `<dialog ref={dialogRef}>`:
  - Đồng bộ `isOpen` với `showModal()` / `close()` trong `useEffect`, lưu `previouslyFocused = document.activeElement` trước khi mở và `.focus()` lại khi đóng.
  - Lắng nghe sự kiện `cancel` của native `<dialog>` để gọi `e.preventDefault(); onClose();` (giữ React state là nguồn chân lý duy nhất).
  - Bấm vào backdrop (`e.target === dialogRef.current`) sẽ gọi `onClose()` khi `closeOnBackdropClick = true`.
- [x] **Bước 3:** Cập nhật `frontend/src/shared/ui/ConfirmDialog.tsx`: dùng `Dialog` native mới; với `variant === 'danger'` tự đặt `initialFocusRef` vào nút **Hủy bỏ** để tránh bấm nhầm `Enter` xóa dữ liệu.
- [x] **Bước 4:** Tạo `frontend/src/shared/ui/Drawer.tsx` dùng `<dialog>.showModal()`:
  - Header cố định đỉnh (`shrink-0`), body cuộn độc lập (`flex-1 overflow-y-auto`), footer cố định đáy (`shrink-0 bg-surface border-t`).
  - Ở `< 640px`, nếu `mobileSheet = true` thì neo đáy (`rounded-t-2xl max-h-[90dvh]`), ngược lại trượt full width.
- [x] **Bước 5:** Tạo `frontend/src/shared/ui/PopoverMenu.tsx`:
  - Dùng `popover="auto"` trên menu panel + `togglePopover()` / `hidePopover()` (có fallback sạch nếu trình duyệt cũ không hỗ trợ `showPopover`).
  - Khi mở, đo `triggerRect` và `menuRect` bằng `getBoundingClientRect()` để đặt `position: fixed; top/left`, tự lật lên trên nếu khoảng trống dưới `< menuHeight + 16px`, và đóng tự động khi cuộn trang hoặc bấm `Esc`.
  - Hỗ trợ điều hướng phím `ArrowDown` / `ArrowUp` / `Home` / `End` giữa các `role="menuitem"`.
  - Cập nhật `DropdownMenu.tsx` sử dụng `PopoverMenu` bên trong và không còn lồng `<div role="button">` bọc `<Button>`.
- [x] **Bước 6:** Tạo `frontend/src/shared/patterns/AuditConfirmDialog.tsx` & `src/shared/patterns/index.ts`:
  - Hiển thị mô tả hậu quả hành động, danh sách chip `presetReasons` bấm vào điền nhanh vào `Textarea`, nút Confirm bị disable cho đến khi `reason.trim().length >= minReasonLength` (mặc định `8`), reset `reason` mỗi khi đóng/mở lại.
- [x] **Bước 7:** Export đầy đủ từ `src/shared/ui/index.ts` và thêm mục thử nghiệm `Drawer`, `PopoverMenu` (đặt trong 1 bảng có `overflow-x-auto`), `AuditConfirmDialog` vào `UIShowcasePage.tsx` để test trực quan.

**Cổng kiểm chứng (`Gate RD-02`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay tại `/showcase`:
  1. Mở `Dialog` và `Drawer`, bấm `Tab` liên tục xác nhận focus bị giữ bên trong, bấm `Esc` đóng và focus quay đúng về nút vừa bấm.
  2. Mở `PopoverMenu` ở cột cuối của bảng có cuộn ngang → menu nổi lên trên top-layer, không bị cắt mép.
  3. Mở `AuditConfirmDialog` → nút xác nhận bị khóa khi chưa nhập đủ lý do; bấm chip gợi ý → nút sáng lên và trả đúng `{ reason }`.

---

### `RD-03` — `DataTable` Responsive (`@container`), `Tabs`, `SegmentedControl`, `MoneyInput` & Shared Patterns `[DONE — 2026-12-06]`

- **Phụ thuộc:** `RD-01` | **Song hành BE:** Độc lập (GĐ 1 — làm ngay)
- **Mục tiêu:** Xây bộ linh kiện nghiệp vụ tốc độ cao mà mọi màn hình Dashboard & Storefront đều dùng chung, bảo đảm bảng dữ liệu hiển thị đẹp trên cả màn hình `1440px`, khi mở kèm `Drawer 580px`, và trên điện thoại `375px`.

**Files:**
- Tạo mới trong `frontend/src/shared/ui/`:
  - `Tabs.tsx` — thanh tab ngang có badge đếm số lượng (`count`) và mũi tên phím `ArrowLeft`/`ArrowRight`.
  - `SegmentedControl.tsx` — công tắc chọn chế độ (`Thuê` / `Mua`, `Đơn thuê` / `Trạm QR` / `Đơn bán`).
  - `MoneyInput.tsx` — ô nhập tiền VND tự động phân tách dấu chấm nghìn (`1.250.000`), hậu tố `₫`, xuất giá trị `number`, font `tabular-nums`, chặn ký tự chữ cái.
  - `Checkbox.tsx` & `Switch.tsx` — dùng cho Checklist phụ kiện (`7A`), ma trận quyền RBAC, bật/tắt Publish sản phẩm.
  - `DataTable.tsx` — bảng dữ liệu cấp độ SaaS có `sticky thead`, trạng thái `isLoading` (skeleton rows), `emptyState`, sắp xếp cột cơ bản, và **`@container` tự chuyển sang Mobile Card-Row khi chiều rộng container `< 640px`**.
- Tạo mới trong `frontend/src/shared/patterns/`:
  - `PageHeader.tsx` — tiêu đề trang chuẩn (`title`, `subtitle`, `badge`, `actions` phải) không còn tag `Task F02-xx`.
  - `FilterToolbar.tsx` — thanh tìm kiếm + nhóm Filter Chips (có số đếm) + bộ lọc phụ + nút Xóa lọc.
  - `QrScannerInput.tsx` — ô nhập/quét mã QR (auto-focus, nhận trực tiếp chuỗi Enter từ máy bắn mã vạch USB, nút mở camera nếu thiết bị hỗ trợ `BarcodeDetector` hoặc fallback hướng dẫn gõ tay rõ ràng).
  - `MoneySummaryList.tsx` — khối bảng kê dòng tiền (`label`, `amount`, `tone`, `isTotal`, `helperText`) căn phải `tabular-nums font-mono` (dùng cho báo giá thuê, sổ cái cọc, tổng đơn bán).
- Sửa:
  - `frontend/src/shared/ui/index.ts` và `frontend/src/shared/patterns/index.ts`.
  - `frontend/src/features/showcase/pages/UIShowcasePage.tsx` (bổ sung ví dụ chạy thử các component mới).

**Interfaces:**
- `DataTableColumn<T>`: `{ id: string; header: React.ReactNode; cell: (row: T) => React.ReactNode; align?: 'left' | 'right' | 'center'; hideOnMobile?: boolean; mobileLabel?: string; isMobilePrimary?: boolean; widthClass?: string; }`
- `DataTableProps<T>`: `{ data: T[]; columns: DataTableColumn<T>[]; getRowKey: (row: T) => string; onRowClick?: (row: T) => void; isLoading?: boolean; skeletonRows?: number; emptyState?: React.ReactNode; stickyHeader?: boolean; pagination?: PaginationProps; className?: string; }`
- `MoneyInputProps`: `{ value: number; onChange: (value: number) => void; min?: number; max?: number; isError?: boolean; sizeVariant?: 'sm' | 'md' | 'lg'; placeholder?: string; disabled?: boolean; id?: string; }`
- `TabsProps`: `{ items: { id: string; label: string; count?: number; icon?: React.ReactNode; disabled?: boolean }[]; activeId: string; onChange: (id: string) => void; className?: string; }`
- `QrScannerInputProps`: `{ onScan: (code: string) => void; placeholder?: string; autoFocus?: boolean; isLoading?: boolean; className?: string; }`

**Checklist từng bước:**
- [x] **Bước 1:** Tạo `Checkbox.tsx`, `Switch.tsx`, `Tabs.tsx`, `SegmentedControl.tsx` trong `src/shared/ui/` (dùng 100% token semantic, tối thiểu vùng chạm `44px` trên mobile hoặc hit-area đầy đủ).
- [x] **Bước 2:** Tạo `MoneyInput.tsx` dùng `formatVnd(..., { showSymbol: false })` và `parseVndInput` từ `@/shared/utils/currency`, đảm bảo `inputMode="numeric"` để mobile bật bàn phím số.
- [x] **Bước 3:** Tạo `DataTable.tsx` bọc trong wrapper `@container`:
  - `>= @xl` (`640px` container): render `<table>` với `thead sticky top-0 z-10 bg-surface-subtle`.
  - `< @xl` (`< 640px` container): tự động chuyển sang danh sách Card-Row gọn, lấy cột `isMobilePrimary` làm tiêu đề card và các cột còn lại (không gắn `hideOnMobile`) dạng cặp `mobileLabel : value`.
- [x] **Bước 4:** Tạo `PageHeader.tsx`, `FilterToolbar.tsx`, `QrScannerInput.tsx`, `MoneySummaryList.tsx` trong `src/shared/patterns/`.
- [x] **Bước 5:** Export toàn bộ qua barrel và cập nhật demo tương tác trên `UIShowcasePage.tsx`.

**Cổng kiểm chứng (`Gate RD-03`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay tại `/showcase`:
  1. Thu hẹp cửa sổ trình duyệt xuống `375px` → `DataTable` tự chuyển mượt sang Card-Row không tràn ngang.
  2. Gõ `1500000` vào `MoneyInput` → tự định dạng `1.500.000`, gõ chữ cái không ăn.
  3. Gõ `DX-EM-01` + `Enter` trong `QrScannerInput` → bắn callback `onScan('DX-EM-01')` và tự xóa ô sẵn sàng cho mã tiếp theo.

---

### `RD-04` — Chuẩn Hóa `shared/http`, Cô Lập `src/devtools/` & Tách Lazy Bundles trên Router `[DONE — 2026-12-06]`

- **Phụ thuộc:** `RD-01` | **Song hành BE:** Phase 0 / 1 BE
- **Mục tiêu:** Hoàn thiện hạ tầng tầng 4 (`shared/http`) và tầng 5 (`devtools/`), gỡ toàn bộ nút giả lập dev ra khỏi giao diện Production, và tách nhỏ `AppRouter.tsx` theo từng cổng bằng `React.lazy()` để loại bỏ hoàn toàn cảnh báo bundle `> 500 kB`.

**Files:**
- Tạo mới:
  - `frontend/src/shared/http/client.ts`, `frontend/src/shared/http/types.ts`, `frontend/src/shared/http/token-manager.ts`, `frontend/src/shared/http/index.ts` *(Lưu ý: di chuyển/giữ nguyên 100% logic đã cập nhật trong `src/shared/api/{client,types,token-manager}.ts`, để lại re-export mỏng tại `src/shared/api/index.ts` để không gãy code cũ)*.
  - `frontend/src/devtools/demo-store.ts` (di chuyển từ `src/shared/demo/demo-store.ts`, giữ shim re-export tạm tại `src/shared/demo/demo-store.ts` cho các view cũ chưa chuyển).
  - `frontend/src/devtools/DevSimulatorToolbar.tsx` — thanh nổi nhỏ thu gọn được ở góc dưới trái (chỉ render khi `import.meta.env.DEV || import.meta.env.VITE_ENABLE_DEV_TOOLS === 'true'`), chứa chuyển đổi Shop, chuyển đổi 5 Role (`PLATFORM_ADMIN`, `SHOP_OWNER`, `SHOP_MANAGER`, `SHOP_STAFF`, `CUSTOMER`), nút mở `/showcase`, và nút Reset dữ liệu mẫu.
  - `frontend/src/devtools/UIShowcasePage.tsx` (chuyển từ `src/features/showcase/pages/UIShowcasePage.tsx`).
  - `frontend/src/app/router/storefront.routes.tsx`, `dashboard.routes.tsx`, `platform.routes.tsx` — tách cấu hình route theo 3 cổng, dùng `React.lazy()` cho từng page/layout.
- Sửa:
  - `frontend/src/app/router/AppRouter.tsx` — bọc `<Suspense fallback={<LoadingState />}>`, chỉ đăng ký `/showcase` khi `import.meta.env.DEV`, gắn `<DevSimulatorToolbar />` ở ngoài cùng khi ở chế độ dev.
  - `frontend/src/app/layouts/AppHeader.tsx` — bỏ hẳn các nút giả lập Role / Reset Demo ra khỏi Header Marketing.
  - `frontend/src/app/layouts/PlatformAdminLayout.tsx` — bỏ các nút dev khỏi header quản trị nền tảng.
- Xóa:
  - `frontend/src/features/showcase/` (sau khi chuyển sang `src/devtools/UIShowcasePage.tsx`).

**Interfaces:**
- **Produces:**
  - `@/shared/http`: `apiClient`, `tokenManager`, `ProblemDetail`, `ApiRequestError`.
  - `@/devtools/DevSimulatorToolbar`: component độc lập tự ẩn hoàn toàn khi build production (`VITE_ENABLE_DEV_TOOLS !== 'true'`).

**Checklist từng bước:**
- [x] **Bước 1:** Kiểm tra `git diff frontend/src/shared/api/` để bảo toàn tuyệt đối logic refresh/RFC-9457 đang có, dựng `src/shared/http/*` (re-export đơn nguồn tới `src/shared/api/{client,types,token-manager}` để giữ nguyên diff đang mở và chỉ có 1 singleton `inMemoryAccessToken`/`isRefreshing`).
- [x] **Bước 2:** Chuyển `demo-store.ts` & `UIShowcasePage.tsx` vào `src/devtools/`, giữ shim tại `src/shared/demo/demo-store.ts` để các trang cũ ở GĐ 3–5 vẫn chạy bình thường.
- [x] **Bước 3:** Xây `DevSimulatorToolbar.tsx` có thể thu gọn thành 1 nút viên thuốc nhỏ `DEV` ở góc dưới trái để không che giao diện chính.
- [x] **Bước 4:** Xóa khối chuyển Role / Reset Demo khỏi `AppHeader.tsx` (kèm bổ sung Mobile Menu `<Drawer>`) và xóa nút giả lập Loading/Error khỏi `PlatformAdminLayout.tsx`.
- [x] **Bước 5:** Tách `AppRouter.tsx` với `React.lazy()` cho `StorefrontLayout`, `ShopDashboardLayout`, `PlatformAdminLayout`, `UIShowcasePage`, `DevSimulatorToolbar`, các trang Auth và các page con.

**Cổng kiểm chứng (`Gate RD-04`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → **0 lỗi** và đầu ra `vite build` tách rõ thành nhiều chunk nhỏ (`< 350 kB/chunk`, **không còn cảnh báo `> 500 kB`**).
- Demo tay: Mở `/`, `/shop/lua-vang`, `/dashboard/lua-vang` thấy nút `DEV` nhỏ ở góc dưới trái hoạt động đổi role/reset; chạy `vite preview` bản production không hiện nút `DEV`.

---

### `RD-05` — Dựng `domains/auth` + `domains/tenant`, Sửa Role Model (`SHOP_MANAGER`) & Redesign Cụm Auth `[DONE — 2026-12-06]`

- **Phụ thuộc:** `RD-02`, `RD-04` | **Song hành BE:** Phase 1 & Phase 2 BE (`B02`, `B03`)
- **Mục tiêu:** Sửa dứt điểm 3 lỗi nghiêm trọng phát hiện trong Audit (`ROLE_SHOP_MANAGER` bị 403, lệch mật khẩu nút demo trên `LoginPage`, shop mặc định `aurora-boutique` rỗng 0 sản phẩm/đơn) và chuẩn hóa cụm màn hình Đăng nhập / Đăng ký / Quên mật khẩu / Chọn Cửa hàng / Tạo Cửa hàng.

**Files:**
- Tạo mới trong `frontend/src/domains/auth/`:
  - `auth.types.ts` — bổ sung đầy đủ 5 vai trò: `'ROLE_PLATFORM_ADMIN' | 'ROLE_SHOP_OWNER' | 'ROLE_SHOP_MANAGER' | 'ROLE_SHOP_STAFF' | 'ROLE_CUSTOMER'`, `AuthUser`, `AuthSessionItem`, `LoginRequestDto`, `LoginResponseDto`, `RegisterRequestDto`.
  - `auth.api.ts` — nối endpoint thật `POST /v1/auth/login`, `POST /v1/auth/register`, `POST /v1/auth/refresh`, `POST /v1/auth/logout`, `GET /v1/me/sessions`, `DELETE /v1/me/sessions/{id}` (kèm fallback sạch khi chạy demo offline).
  - `AuthContext.tsx` & `index.ts` (di chuyển từ `src/features/auth/context/AuthContext.tsx`, giữ re-export tạm nếu cần).
- Tạo mới trong `frontend/src/domains/tenant/`:
  - `tenant.types.ts` — `ShopSummary`, `ShopSettings` (đủ cấu hình `1A–8A`: `businessHours`, `verificationSlaMinutes`, `autoHoldMaxItems`, `pickupNoShowHours`, `lateReturnGraceMinutes`, `durationMode`, `alterationPreBufferHours`, `managerEarlyRefundCap`), `SubscriptionQuota`, `StaffMember`, `ShopInvitation`.
  - `shop.api.ts` — `getMyShops()`, `createShop()`, `getPublicShopBySlug()`, `updateSettings()`, `changeSlug()`, `getSubscriptionQuota()`.
  - `staff.api.ts` — `listMembers()`, `listInvitations()`, `inviteStaff()`, `revokeInvitation()`, `updateMemberStatus()`, `updateRolePermissions()`.
  - `index.ts`.
- Sửa:
  - `frontend/src/app/guards/RoleGuard.tsx` & `frontend/src/app/router/dashboard.routes.tsx` — bổ sung `'ROLE_SHOP_MANAGER'` vào `allowedRoles` của `/dashboard/:shopSlug`.
  - `frontend/src/devtools/demo-store.ts` — thêm dữ liệu mẫu đầy đủ (sản phẩm, mã QR, đơn thuê, lịch thử) cho `aurora-boutique` và đồng bộ mật khẩu đăng nhập thử khớp 100% giữa `LoginPage` và `AuthContext`.
  - `frontend/src/features/auth/pages/LoginPage.tsx`, `RegisterPage.tsx`, `ForgotPasswordPage.tsx` — redesign theo 2 cột gọn (Form sạch không màu nâu `#755548` thô, dùng token `bg-canvas`/`bg-surface`/`bg-primary`, nút điền nhanh tài khoản demo chỉ hiện ở `DEV`, luồng `RegisterPage` → tự động hướng sang tạo Shop đầu tiên nếu chọn đăng ký Chủ cửa hàng).
  - `frontend/src/features/dashboard/customers-staff/CreateShopDialog.tsx` — chuyển sang dùng `Dialog` native (`RD-02`), auto-sinh slug chuẩn không dấu tiếng Việt, gọi `shopApi.createShop()`.
  - `frontend/src/features/auth/pages/AccountSessionsPage.tsx` (mới, gắn route `/account/security` cho Phase 1 BE `Slice P1.3` — xem & thu hồi phiên đăng nhập thiết bị).

**Interfaces:**
- **Consumes:** `apiClient` (`@/shared/http`), `Dialog`, `Button`, `Input`, `FormField`, `Badge` (`@/shared/ui`).
- **Produces:**
  - `@/domains/auth`: `AuthProvider`, `useAuth`, `authApi`, `UserRole`, `AuthUser`.
  - `@/domains/tenant`: `shopApi`, `staffApi`, `ShopSummary`, `ShopSettings`, `SubscriptionQuota`.

**Checklist từng bước:**
- [x] **Bước 1:** Dựng `src/domains/auth/*` với đủ 5 role (có `ROLE_SHOP_MANAGER`) và `authApi` chuẩn hợp đồng Phase 1 BE.
- [x] **Bước 2:** Dựng `src/domains/tenant/*` bao gồm `shopApi` (kế thừa `src/shared/api/shop.api.ts`) và `staffApi` + kiểu `ShopSettings` đủ trường `1A–8A`.
- [x] **Bước 3:** Cập nhật `RoleGuard` cho phép `['ROLE_SHOP_OWNER', 'ROLE_SHOP_MANAGER', 'ROLE_SHOP_STAFF', 'ROLE_PLATFORM_ADMIN']` vào `/dashboard/:shopSlug`.
- [x] **Bước 4:** Bổ sung seed mẫu cho `aurora-boutique` trong `src/devtools/demo-store.ts` và đồng bộ bộ tài khoản thử đủ 5 vai trò.
- [x] **Bước 5:** Redesign `LoginPage.tsx`, `RegisterPage.tsx`, `ForgotPasswordPage.tsx`, `ShopSelectorPage.tsx` (bỏ toàn bộ HEX `#755548`/`#3E302C`, dùng `font-sans`, căn chỉnh rõ ràng cho mobile & desktop) và tạo `AccountSessionsPage.tsx` (`/account/security`).
- [x] **Bước 6:** Nâng cấp `CreateShopDialog.tsx` dùng native `Dialog` và gọi `shopApi.createShop()`.

**Cổng kiểm chứng (`Gate RD-05`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay:
  1. Đăng nhập thử đủ 5 vai trò (đặc biệt `SHOP_MANAGER` vào `/dashboard/aurora-boutique`) → không còn 403, thấy dữ liệu đầy đủ ngay.
  2. Thử mở `/register` → đăng ký tài khoản chủ shop mới → chuyển sang bước chọn/tạo shop không bị màn hình trắng.
  3. Mở `/account/security` thấy danh sách thiết bị/phiên đăng nhập.

---

### `RD-06` — Redesign `ShopDashboardLayout` (Sidebar 6 Nhóm + Top Command & QR Lookup Bar) `[DONE — 2026-12-06]`

- **Phụ thuộc:** `RD-02`, `RD-05` | **Song hành BE:** Phase 2 BE (`F02-01`, `F02-17`)
- **Mục tiêu:** Thay Sidebar cũ thiếu mục, có nút collapse hỏng và quota giả bằng khung điều hành 6 phân hệ khoa học, phân quyền hiển thị theo Role (`Owner / Manager / Staff`), tích hợp thanh tìm kiếm & tra nhanh mã QR (`⌘K`) ở Top Bar.

**Files:**
- Tạo mới:
  - `frontend/src/app/layouts/components/DashboardSidebar.tsx` — Sidebar 6 phân hệ chính + Cấu hình + thẻ Quota thực từ `domains/tenant`.
  - `frontend/src/app/layouts/components/DashboardTopBar.tsx` — Breadcrumb ngữ cảnh + **Top Command / QR Quick Lookup (`⌘K`)** + nút `+ Đơn Walk-in` + Chuông cảnh báo xung đột + Menu tài khoản (`PopoverMenu`).
  - `frontend/src/app/layouts/components/QuickLookupDialog.tsx` — Hộp thoại `⌘K` tìm nhanh theo Mã QR (`DX-...`), Mã đơn (`ORD-...`) hoặc SĐT khách và nhảy thẳng tới Drawer đơn / chi tiết QR.
- Sửa:
  - `frontend/src/app/layouts/ShopDashboardLayout.tsx` — hợp nhất 2 component trên, giữ nguyên state thu gọn sidebar (`localStorage` key `dx_sidebar_collapsed`), Mobile dùng `<Drawer side="left">` thật.
  - `frontend/src/app/router/dashboard.routes.tsx` — chuẩn hóa 7 đường dẫn sạch và giữ `<Navigate replace>` cho URL cũ (`/products` → `/inventory`, `/availability` → `/schedule`, `/fittings` → `/schedule?tab=fittings`, `/staff` → `/customers-staff?tab=staff`).

**Cấu trúc 6 Nhóm + 1 Cấu hình khóa cứng trên Sidebar:**
1. `Bàn làm việc` (`/dashboard/:shopSlug`) — *Owner, Manager, Staff*
2. `Đơn hàng & Giao nhận` (`/dashboard/:shopSlug/orders`) — *Owner, Manager, Staff*
3. `Lịch khả dụng & Thử đồ` (`/dashboard/:shopSlug/schedule`) — *Owner, Manager, Staff*
4. `Sản phẩm & Kho QR` (`/dashboard/:shopSlug/inventory`) — *Owner, Manager, Staff*
5. `Tài chính, Cọc & Sự cố` (`/dashboard/:shopSlug/finance`) — *Owner, Manager (đầy đủ); Staff (chế độ thu/lập biên bản, ẩn doanh thu tổng)*
6. `Khách hàng & Nhân sự` (`/dashboard/:shopSlug/customers-staff`) — *Owner, Manager (Khách + Nhân sự); Staff (chỉ Khách hàng)*
7. *(Ngăn cách đáy)* `Cấu hình Shop & Gói cước` (`/dashboard/:shopSlug/settings`) — *Owner, Manager (ẩn chuyển nhượng chủ sở hữu với Manager)*

**Checklist từng bước:**
- [x] **Bước 1:** Dựng `DashboardSidebar.tsx` với nút thu gọn `w-64` ↔ `w-16` hoạt động mượt (lưu trạng thái `localStorage`, hiển thị `title` tooltip khi thu gọn), lọc item tự động theo `user.role`.
- [x] **Bước 2:** Hiển thị thẻ `Quota` ở chân Sidebar đọc từ `shopApi.getSubscriptionQuota(shopSlug)` (`qrUsed / qrLimit`, `staffUsed / staffLimit`, thanh tiến độ đổi màu cảnh báo vàng khi `>= 80%`, đỏ khi `>= 100%` hoặc `GRACE_PERIOD`/`RESTRICTED`).
- [x] **Bước 3:** Dựng `DashboardTopBar.tsx` + `QuickLookupDialog.tsx` bắt phím tắt `Cmd+K` / `Ctrl+K`: gõ mã QR hoặc SĐT trả kết quả phân nhóm (*Đơn thuê*, *Mã QR*, *Khách hàng*).
- [x] **Bước 4:** Cập nhật `ShopDashboardLayout.tsx` (dùng native `<Drawer side="left">` cho mobile) và thêm banner cảnh báo mỏng trên cùng khi gói đang ở `GRACE_PERIOD` hoặc `RESTRICTED` (nêu rõ vẫn mở quyền giao/trả/hoàn cọc đơn cũ theo `T2B`).
- [x] **Bước 5:** Cập nhật `dashboard.routes.tsx` giữ đủ redirect tương thích URL cũ.

**Cổng kiểm chứng (`Gate RD-06`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay:
  1. Trên desktop `1366×768`: Sidebar hiển thị đủ 6 mục + Cấu hình + Quota mà không phải cuộn; bấm thu gọn/mở rộng mượt.
  2. Bấm `Ctrl+K` (hoặc `Cmd+K`) mở hộp tra cứu nhanh, gõ `DX-` thấy ngay danh sách mã QR khớp.
  3. Đổi role sang `SHOP_STAFF` → ẩn mục `Cấu hình Shop` và chuyển nhãn mục 6 thành `Khách hàng`.

---

> ### Mốc Bàn Giao Giữa Kỳ (Sau `RD-06`)
> Từ **`RD-07` trở đi**, áp dụng **Phương án A**: trước khi làm từng `RD-xx`, kiểm tra endpoint Backend của Phase tương ứng đã mở chưa — nếu đã có thì gọi thẳng API thật trong `src/domains/*`, nếu chưa thì giữ fallback `devtools/demo-store.ts` trong cùng hàm API để giao diện chạy được ngay và đổi sang API thật mà không sửa JSX.

---

### `RD-07` — Dựng `domains/rental` & Redesign `TodayDeskPage` (Bàn Làm Việc Ca Trực)

- **Phụ thuộc:** `RD-03`, `RD-06` | **Song hành BE:** Phase 5 BE (`B08`, `F02-08`)
- **Mục tiêu:** Thay `ShopDashboardHomeView` (đang hardcode dữ liệu giả) bằng Bàn làm việc ca trực 100% dữ liệu thực, nhìn trong 3 giây thấy ngay việc gấp nhất phải làm.

**Files:**
- Tạo mới trong `frontend/src/domains/rental/`:
  - `rental.types.ts` — `RentalOrder`, `RentalOrderStatus`, `HoldStage` (`AWAITING_TRANSFER`, `AWAITING_VERIFICATION`, `STAFF_REVIEW_HOLD`, `CONFIRMED`, `EXPIRED`), `OperationalConflict`, `FittingAppointment`, `ReturnBatch`.
  - `rental.mappers.ts` — bảng ánh xạ trạng thái tiếng Việt + `BadgeTone` thống nhất toàn hệ thống (dùng chung cho cả Dashboard và Storefront).
  - `booking.api.ts` & `operations.api.ts` & `pricing.api.ts` & `index.ts`.
- Tạo mới trong `frontend/src/features/dashboard/overview/`:
  - `TodayDeskPage.tsx` — trang `/dashboard/:shopSlug`.
  - `UrgentAlertsStrip.tsx` — dải cảnh báo khẩn (chỉ hiện khi có đơn `AWAITING_VERIFICATION` sắp hết SLA, đơn quá giờ nhận `No-Show`, hoặc `operational_conflicts` đang `OPEN`).
  - `DailyDispatchTabs.tsx` — bảng điều phối 3 tab (`Cần đối soát & Duyệt` · `Giao hôm nay` · `Nhận trả hôm nay`), mỗi dòng có nút 1 chạm mở thẳng Drawer xử lý.
  - `TodayFittingSidebar.tsx` — cột phải lịch hẹn thử đồ hôm nay (khung 30p) + thanh tổng quan tình trạng kho QR.

**Checklist từng bước:**
- [ ] **Bước 1:** Dựng `src/domains/rental/{rental.types,rental.mappers,booking.api,operations.api,pricing.api,index}.ts` hỗ trợ gọi API thật và fallback `devtools/demo-store`.
- [ ] **Bước 2:** Tạo `UrgentAlertsStrip.tsx` tính cảnh báo trực tiếp từ dữ liệu `domains/rental`.
- [ ] **Bước 3:** Tạo `TodayDeskPage.tsx` gồm 4 thẻ Action KPI (bấm vào chuyển thẳng sang `/orders?filter=...`; thẻ 4 hiển thị *Tổng cọc đang giữ* với Owner/Manager và *Đồ đang giặt/sửa* với Staff) + bố cục 2 cột `8/4` (`DailyDispatchTabs` trái, `TodayFittingSidebar` phải).
- [ ] **Bước 4:** Nối `TodayDeskPage` vào route index của `dashboard.routes.tsx`.

**Cổng kiểm chứng (`Gate RD-07`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay: Mở `/dashboard/lua-vang`, xác nhận 0 số liệu hardcode; bấm vào thẻ KPI *"Chờ đối soát"* điều hướng đúng sang danh sách đã lọc.

---

### `RD-08` — `OrdersPage` & `RentalOrderDetailDrawer` (Tích Hợp `1A`, `2A`, `3A`)

- **Phụ thuộc:** `RD-02`, `RD-03`, `RD-07` | **Song hành BE:** Phase 5 BE (`Slice P5.1–P5.4`, `F02-08`, `F02-09`)
- **Mục tiêu:** Thay thế Placeholder `/orders` bằng trung tâm quản lý Đơn thuê + Slide-over Drawer `580px` cho phép nhân viên xử lý trọn vòng đời 1 đơn mà không phải nhảy trang.

**Files:**
- Tạo mới trong `frontend/src/features/dashboard/orders/`:
  - `OrdersPage.tsx` — trang `/dashboard/:shopSlug/orders`, có `SegmentedControl` chuyển giữa `Đơn Thuê` | `Trạm Quét Giao/Trả QR` | `Đơn Bán`, `FilterToolbar` theo vòng đời (`1A/2A`), và `DataTable` bấm dòng nào mở `RentalOrderDetailDrawer`.
  - `RentalOrderDetailDrawer.tsx` — `<Drawer size="lg">` chia 3 tab gọn (*Tổng quan & Đồ thuê* · *Thanh toán & Cọc* · *Nhật ký & Sự cố*) + **Thanh Hành Động Ngữ Cảnh cố định đáy** tự đổi nút theo trạng thái đơn.
  - `ReallocateUnitModal.tsx` — đổi mã QR nguyên tử (`O7A`) chọn từ danh sách QR trống cùng variant (hoặc khác variant có xác nhận chênh lệch giá).

**Quy tắc Thanh Hành Động Ngữ Cảnh đáy Drawer (khóa chặt theo `1A–5A`):**
- `PENDING_REVIEW` (đơn đoàn > `auto_hold_max_items` hoặc cần sửa phức tạp `2A`): nút chính **`Tạm giữ bộ QR tư vấn (STAFF_REVIEW_HOLD — 90p)`**.
- `AWAITING_VERIFICATION` (`1A`): hiện ảnh/mã giao dịch khách báo + nút chính **`Xác minh đã nhận tiền (Verify)`** + nút phụ **`Từ chối biên lai`** (dùng `AuditConfirmDialog`, tăng bộ đếm báo khống).
- `CONFIRMED`: nút chính **`Mở Trạm Quét QR Bàn Giao`** + nút phụ `Đổi mã QR` + nút **`Hủy No-Show (3A)`** (chỉ bật cho Manager/Owner khi quá `pickup_at + pickup_no_show_hours`, bắt buộc mở `AuditConfirmDialog` ghi log đã gọi khách).
- `IN_PROGRESS` / `PARTIALLY_RETURNED`: nút chính **`Nhận trả đồ & Chấm QC`**.
- `SETTLEMENT_PENDING`: hiện tóm tắt công thức `5A` + nút chính **`Đi tới Hoàn cọc`**.

**Checklist từng bước:**
- [ ] **Bước 1:** Tạo `OrdersPage.tsx` với `SegmentedControl`, `FilterToolbar` (đọc/ghi query param `?mode=...&status=...`), và `DataTable` responsive.
- [ ] **Bước 2:** Xây `RentalOrderDetailDrawer.tsx` có thanh CTA dính đáy đổi động theo trạng thái và kiểm quyền Role (`Owner/Manager/Staff`).
- [ ] **Bước 3:** Xây `ReallocateUnitModal.tsx` (cảnh báo giữ nguyên QR cũ nếu đổi thất bại `T03`).
- [ ] **Bước 4:** Thay thế `DashboardSubpagePlaceholder` ở route `orders` trong `dashboard.routes.tsx`.

**Cổng kiểm chứng (`Gate RD-08`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay: Mở `/dashboard/lua-vang/orders` → bấm vào 1 đơn → Drawer mở mượt không làm mất vị trí cuộn của bảng → thử thao tác `STAFF_REVIEW_HOLD`, Verify thanh toán, và thử `Hủy No-Show` xác nhận bắt buộc nhập lý do liên hệ khách.

---

### `RD-09` — `QrFulfilmentStation` (Giao/Trả Đa Đợt `4A/7A`) & `WalkInPosDrawer` (`6A`)

- **Phụ thuộc:** `RD-08` | **Song hành BE:** Phase 5 & 6 BE (`Slice P5.1`, `P6.1`, `P6.2`, `F02-10`, `F02-11`)
- **Mục tiêu:** Số hóa 2 tác nghiệp nóng nhất tại quầy: Quét QR xuất kho / nhận trả từng đợt (kèm Checklist phụ kiện `7A` & ân hạn 60p `4A`) và tạo nhanh đơn Walk-in / Zalo chỉ cần Tên + SĐT (`6A`).

**Files:**
- Tạo mới trong `frontend/src/features/dashboard/orders/`:
  - `QrFulfilmentStation.tsx` — gắn vào tab `Trạm Quét Giao/Trả QR` (`/orders?mode=fulfilment`).
  - `HandoverChecklistPanel.tsx` — đèn kiểm điều kiện tài chính (`100% tiền thuê + 100% cọc đã VERIFIED` theo `Z1A`, nếu thiếu cho thu nốt tại chỗ) + danh sách mã QR cần quét + **`Checkbox` cho từng phụ kiện đi kèm (`7A`)**.
  - `ReturnBatchPanel.tsx` — hỗ trợ nhận trả từng phần (`ReturnBatch`, ví dụ 8/10 bộ), bộ tính trả trễ tự động kiểm `late_return_grace_minutes` (`60p` miễn phí `4A`, vượt 60p tính block 24h ceil kèm nút `Miễn/Giảm phí` cho Manager/Owner qua `AuditConfirmDialog`), chọn kết quả QC từng chiếc (`NORMAL` → Giặt hấp / `NEEDS_RESTORATION` → Tháo chỉ `8A` / `DAMAGED` → bung nhanh form lập biên bản sự cố) + tick kiểm đếm lại phụ kiện (`MISSING_ACCESSORY`).
  - `WalkInPosDrawer.tsx` — `<Drawer size="lg">` tạo đơn thuê tại quầy (gõ SĐT tự gợi ý khách cũ `customer_profiles`, chọn đồ + ngày nhận/trả tự tính báo giá + quyền `DEPOSIT_OVERRIDE` cho Manager/Owner kèm `AuditConfirmDialog`).

**Checklist từng bước:**
- [ ] **Bước 1:** Tạo `QrFulfilmentStation.tsx` với `QrScannerInput` auto-focus ở đỉnh, tự nhận diện mã QR thuộc đơn sắp giao (`CONFIRMED`) hay đơn đang thuê (`IN_PROGRESS`/`PARTIALLY_RETURNED`).
- [ ] **Bước 2:** Dựng `HandoverChecklistPanel.tsx` khóa nút *Hoàn tất Bàn giao* nếu chưa đủ điều kiện tài chính `Z1A` hoặc chưa quét đủ QR.
- [ ] **Bước 3:** Dựng `ReturnBatchPanel.tsx` hỗ trợ chọn 1 hoặc nhiều chiếc trả theo đợt, tính ân hạn 60p `4A`, checklist phụ kiện `7A` và đánh dấu `needs_restoration` `8A`.
- [ ] **Bước 4:** Dựng `WalkInPosDrawer.tsx` nối với nút `+ Đơn Walk-in` trên `DashboardTopBar` và `OrdersPage`.

**Cổng kiểm chứng (`Gate RD-09`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay:
  1. Quét mã QR của đơn mới đóng 30% → thấy cảnh báo đỏ chặn bàn giao (chưa đủ 100% thuê + cọc).
  2. Quét mã QR đơn đang thuê, giả lập giờ trả trễ 30p → hiện nhãn xanh *"Trong ân hạn 60 phút — 0 ₫"*; bỏ tick 1 phụ kiện → gắn cờ `MISSING_ACCESSORY`.
  3. Bấm `+ Đơn Walk-in` trên Top Bar → nhập Tên + SĐT → tạo đơn thành công không cần tài khoản `AppUser`.

---

### `RD-10` — Dựng `domains/catalog` & Nâng Cấp `InventoryPage` (Phụ Kiện `7A`, In Tem QR, `SaleStock`, `ReadinessBoard` `8A`)

- **Phụ thuộc:** `RD-03`, `RD-06` | **Song hành BE:** Phase 3 BE (`B05`, `B06`, `F02-04..06`)
- **Mục tiêu:** Chuyển và nâng cấp `ShopInventoryView` sang `features/dashboard/inventory/InventoryPage.tsx` gồm đủ 4 tab (*Mẫu & Combo* · *Mã QR Thực Thể* · *Kho Hàng Bán* · *Bảng Phục Hồi Đồ*), hỗ trợ khai báo phụ kiện đi kèm không tốn quota QR (`7A`) và dàn trang in tem nhiệt `50×30mm` / A4 mà **không cài thêm thư viện ngoài**.

**Files:**
- Tạo mới trong `frontend/src/domains/catalog/`:
  - `catalog.types.ts` — `Category`, `Product` (thêm `includedAccessories: { name: string; qty: number }[]` theo `7A`, `supportsRental`, `supportsSale`, `isPublished`), `ProductVariant` (thêm `garmentMeasurementsCm`: ngực/eo/mông/dài), `RentalUnit`, `SaleStock`, `InventoryMovement`.
  - `catalog.api.ts`, `inventory.api.ts`, `index.ts`.
- Tạo mới trong `frontend/src/features/dashboard/inventory/`:
  - `InventoryPage.tsx` — 4 tab ngang (`Catalog` · `Rental Units` · `Sale Stock` · `Readiness Board`).
  - `ProductFormDrawer.tsx` — thay `ProductFormModal`, chia nhóm gọn: Thông tin & cờ Thuê/Bán, Ảnh sản phẩm (kéo-thả upload presign S3), Biến thể Size/Màu + thông số cm, và **`AccessoryChecklistEditor.tsx`** (thêm/xóa phụ kiện đi kèm, ghi chú rõ *"Không tính vào hạn mức QR"*).
  - `RentalUnitsTab.tsx` & `BatchQrPrintModal.tsx` — tạo lô QR kiểm quota `T4A`, chuyển thanh lý sang kho bán (`convert-to-sale` `INV-02` qua `AuditConfirmDialog`), và khung in tem `@media print` chuẩn khổ `50mm × 30mm` / A4 (hiển thị mã serial monospace đậm + sẵn sàng render `<img src={unit.qrSvgUrl}>` từ Backend khi BE trả về, 0 package ngoài).
  - `SaleStockTab.tsx` — bảng `on_hand` / `reserved` / `available` + điều chỉnh tồn kho qua `AuditConfirmDialog` + lịch sử `inventory_movements`.
  - `ReadinessBoard.tsx` — 3 cột gọn (*Đang Giặt Hấp* · *Đang Sửa Số Đo / Tháo Chỉ `8A`* · *Đang Bảo Dưỡng*) với nút 1 chạm `QC Đạt → Sẵn sàng sớm (ActualReadyAt)`.

**Checklist từng bước:**
- [ ] **Bước 1:** Dựng `src/domains/catalog/*` (đủ `includedAccessories`, `garmentMeasurementsCm`, `SaleStock`, `InventoryMovement`).
- [ ] **Bước 2:** Xây `InventoryPage.tsx`, `ProductFormDrawer.tsx`, `AccessoryChecklistEditor.tsx`.
- [ ] **Bước 3:** Xây `RentalUnitsTab.tsx` & `BatchQrPrintModal.tsx` kèm quy tắc `@media print` trong `globals.css` (khóa `@page { size: 50mm 30mm; margin: 0; }` cho chế độ máy in nhiệt).
- [ ] **Bước 4:** Xây `SaleStockTab.tsx` & `ReadinessBoard.tsx` (1 chạm đánh dấu `ActualReadyAt`).
- [ ] **Bước 5:** Nối `InventoryPage` vào route `inventory` trong `dashboard.routes.tsx`.

**Cổng kiểm chứng (`Gate RD-10`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay: Tạo sản phẩm có 2 phụ kiện đi kèm (`Quần lụa`, `Mấn`) → tạo lô 3 mã QR → kiểm tra bộ đếm Quota QR chỉ tăng `3`; mở `BatchQrPrintModal` kiểm tra bản xem trước in khổ `50×30mm`; bấm `QC Đạt` trên `ReadinessBoard` chuyển thẻ sang `READY`.

---

### `RD-11` — `SchedulePage` (`QrTimelineMatrix` `8A` & `FittingCalendarTab` `6A`)

- **Phụ thuộc:** `RD-07`, `RD-10` | **Song hành BE:** Phase 4 & Phase 6 BE (`B06-11`, `B09-10..13`, `F02-07`, `F02-12`)
- **Mục tiêu:** Chuyển `AvailabilityInspectorView` thành `SchedulePage.tsx` trực quan hóa trục thời gian từng mã QR (bao gồm khoảng sửa số đo trước nhận `8A`, khoảng thuê, đệm giặt hấp 24h và cờ xung đột đỏ) cùng Lịch điều phối Phòng thử đồ 30 phút.

**Files:**
- Tạo mới trong `frontend/src/features/dashboard/schedule/`:
  - `SchedulePage.tsx` — 2 tab ngang: `Lịch Khả Dụng QR` | `Lịch Hẹn Thử Đồ`.
  - `QrTimelineMatrix.tsx` — lưới Gantt 14 / 30 ngày: cột trái sticky tên mẫu + mã QR, trục ngang phân biệt bằng chú giải màu rõ ràng:
    - Nét đứt mảnh: *Sửa số đo trước giao (`block_start_at` `8A`)*
    - Khối đặc màu primary: *Khách thuê chính thức (`CONFIRMED` / `IN_PROGRESS`)*
    - Khối nhạt: *Giữ chỗ tạm (`HELD` / `STAFF_REVIEW_HOLD`)* & *Đệm giặt hấp 24h (`CLEANING`)*
    - Viền đỏ cảnh báo: *Xung đột (`operational_conflicts`)* — bấm vào mở ngay `ReallocateUnitModal` đổi sang QR dự phòng.
  - `FittingCalendarTab.tsx` — lưới khung giờ 30 phút (`09:00–21:00`) hiển thị sức chứa phòng thử (`2/3 phòng`), gắn nhãn *"Lịch thử không giữ mã QR"*, nút 1 chạm: `Khách đã đến`, `Quá 15p không đến (Nhả phòng)`, và **`Chuyển thành Đơn Walk-in`** (mở `WalkInPosDrawer` điền sẵn Tên + SĐT + Mẫu vừa thử).

**Checklist từng bước:**
- [ ] **Bước 1:** Xây `QrTimelineMatrix.tsx` đọc dữ liệu lịch từ `domains/rental` và `domains/catalog`, hỗ trợ lọc theo mẫu/size/trạng thái xung đột.
- [ ] **Bước 2:** Xây `FittingCalendarTab.tsx` kết nối trực tiếp `WalkInPosDrawer` từ `RD-09`.
- [ ] **Bước 3:** Nối `SchedulePage` vào route `schedule` (và redirect `/availability`, `/fittings`) trong `dashboard.routes.tsx`.

**Cổng kiểm chứng (`Gate RD-11`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay: Mở `/dashboard/lua-vang/schedule` → nhìn thấy đủ 3 lớp khối thời gian trên dòng mã QR → chuyển tab `Lịch Hẹn Thử Đồ` → bấm *Chuyển thành Đơn Walk-in* thấy tên/SĐT khách tự điền sẵn.

---

### `RD-12` — Dựng `domains/finance` & Xây `FinancePage` (Sổ Cái Cọc, `DISPUTED` `5A` & Hoàn Cọc 2 Bước)

- **Phụ thuộc:** `RD-08`, `RD-09` | **Song hành BE:** Phase 7 BE (`B10-01..18`, `F02-14`, `F02-15`)
- **Mục tiêu:** Thay thế Placeholder `/finance` bằng Trung tâm Đối soát tách bạch tuyệt đối **Doanh Thu** vs **Quỹ Cọc Đang Giữ (Nợ phải trả)**, thực thi chặt công thức khả hoàn có `open_incident_exposure` (`5A`) và quy trình hoàn cọc 2 bước.

**Files:**
- Tạo mới trong `frontend/src/domains/finance/`:
  - `finance.types.ts` — `PaymentObligation`, `PaymentTransaction`, `DepositAccountSummary` (chứa đủ `verifiedDeposits`, `appliedCharges`, `verifiedRefunds`, `pendingRefundRequests`, `openIncidentExposure`, `availableToRefund`), `RentalIncident` (`REPORTED` | `PENDING_SETTLEMENT` | `DISPUTED` | `SETTLED` | `WAIVED`), `DepositRefundRequest`.
  - `finance.api.ts`, `finance.calculators.ts` (hàm thuần `computeRefundableDeposit(summary)` đối chiếu hiển thị phía client), `index.ts`.
- Tạo mới trong `frontend/src/features/dashboard/finance/`:
  - `FinancePage.tsx` — 4 dải tổng hợp độc lập ở đầu trang (ẩn dải Doanh thu tổng với `SHOP_STAFF`) + 4 tab:
    - `PaymentVerifyQueueTab.tsx` — hàng đợi đối soát báo chuyển khoản (`AWAITING_VERIFICATION`), xem ảnh biên lai private, nút `Verify` / `Reject`.
    - `IncidentsDisputeTab.tsx` — quản lý biên bản sự cố: Staff lập đề xuất → Manager/Owner duyệt mức phí → hỗ trợ trạng thái **`DISPUTED`** (giữ phong tỏa cọc) → Owner/Manager chốt cuối `SETTLED` hoặc `WAIVED` (qua `AuditConfirmDialog`).
    - `DepositRefundsTab.tsx` — hiển thị tường minh công thức 5 thành phần `5A` trên từng đơn, **khóa cứng nút Tạo lệnh hoàn nếu `amount > availableToRefund`**, tách riêng bước `Duyệt lệnh hoàn` (kiểm `manager_early_refund_cap` cho hoàn sớm) và bước `Xác nhận đã chuyển khoản hoàn tiền` (nhập mã UNC).
    - `DailyReconciliationTab.tsx` — chốt ca Tiền mặt / Chuyển khoản theo ngày làm việc + nút Xuất CSV (chỉ Owner/Manager).

**Checklist từng bước:**
- [ ] **Bước 1:** Dựng `src/domains/finance/*` với hàm tính tường minh công thức `5A`.
- [ ] **Bước 2:** Xây `PaymentVerifyQueueTab.tsx` & `IncidentsDisputeTab.tsx` (đủ luồng `DISPUTED` → `SETTLED` / `WAIVED`).
- [ ] **Bước 3:** Xây `DepositRefundsTab.tsx` hiển thị `MoneySummaryList` 5 dòng công thức cọc, chặn hoàn vượt trần khả hoàn, tách 2 bước duyệt & xác minh thực chuyển.
- [ ] **Bước 4:** Xây `DailyReconciliationTab.tsx` và nối `FinancePage` vào route `finance` của `dashboard.routes.tsx` (kiểm ẩn tab/thẻ doanh thu với `SHOP_STAFF`).

**Cổng kiểm chứng (`Gate RD-12`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay:
  1. Tạo 1 sự cố `DISPUTED` trị giá `500.000 ₫` trên đơn có cọc `2.000.000 ₫` → vào tab Hoàn cọc xác nhận `availableToRefund` giảm đúng còn `1.500.000 ₫`, nhập `1.600.000 ₫` bị chặn ngay kèm giải thích số học.
  2. Chuyển role sang `SHOP_STAFF` → xác nhận thẻ Doanh thu tổng & tab Đối soát cuối ngày bị ẩn.

---

### `RD-13` — `CustomersPage`, `StaffRolesPage`, `ShopSettingsPage` (`1A–8A`) & Xóa Code Mồ Côi Dashboard

- **Phụ thuộc:** `RD-06`, `RD-10`, `RD-11`, `RD-12` | **Song hành BE:** Phase 2 & Phase 7 BE (`B03-08..09`, `B04`, `F02-02`, `F02-03`, `F02-17`)
- **Mục tiêu:** Hoàn thiện 2 phân hệ cuối của Dashboard (Khách hàng/Nhân sự & Cài đặt 1A–8A) và **xóa dứt điểm toàn bộ thư mục `src/features/shop-dashboard/` cũ** (gồm file mồ côi `ShopDashboardPage.tsx` 2.982 dòng).

**Files:**
- Tạo mới trong `frontend/src/features/dashboard/customers-staff/`:
  - `CustomersStaffPage.tsx` — 2 tab (`Khách hàng & Số đo` · `Nhân viên & Phân quyền`; ẩn tab Nhân sự với `SHOP_STAFF`).
  - `CustomersTab.tsx` & `CustomerDetailDrawer.tsx` — bảng khách hàng + Drawer lưu số đo 3 vòng (cm), lịch sử đơn thuê/mua, cờ cảnh báo báo CK khống, danh sách Waitlist.
  - `StaffRolesTab.tsx` & `InviteStaffModal.tsx` — danh sách nhân viên active, lời mời `shop_invitations` đang chờ (hiển thị quota `staffUsed/staffLimit`), công tắc bật/tắt quyền theo nhóm chức năng (chặn tự nâng quyền / quyền Owner-only `P2A`), và ô cấu hình `manager_early_refund_cap` (`X1C`).
- Tạo mới trong `frontend/src/features/dashboard/settings/`:
  - `ShopSettingsPage.tsx` — 4 tab cấu hình sạch:
    1. `Nhận diện & Slug`: Logo, màu nhấn shop (xem trước ngay bằng `<TenantThemeScope>`), đổi slug (cảnh báo alias `P7A`), giờ mở cửa (`business_hours`).
    2. `Chính sách Thuê (1A–8A)`: chế độ tính ngày `ROLLING_24H` / `CALENDAR_SLOT` (`4A`), ân hạn trả trễ `60p`, ngưỡng đơn tự giữ chỗ `auto_hold_max_items` (`2A`), giờ `pickup_no_show_hours` (`3A`), SLA đối soát CK (`1A`), buffer giặt 24h & buffer sửa đồ trước nhận (`8A`).
    3. `Bán hàng & Vận chuyển`: phí giao nội thành cố định, ngưỡng freeship (`S6A`), thông tin tài khoản nhận chuyển khoản.
    4. `Gói cước & Sở hữu`: trạng thái gói SaaS, yêu cầu nâng/hạ gói (`T6A/T7A`), và luồng Chuyển nhượng Owner 2 bước (`P3A` — chỉ `SHOP_OWNER`).
- Xóa:
  - Toàn bộ thư mục cũ `frontend/src/features/shop-dashboard/**` (bao gồm `ShopDashboardPage.tsx` 2.982 dòng, `ShopDashboardHomeView.tsx`, `ShopInventoryView.tsx`, `AvailabilityInspectorView.tsx`, `RentalPoliciesView.tsx`).

**Checklist từng bước:**
- [ ] **Bước 1:** Xây `CustomersStaffPage.tsx`, `CustomersTab.tsx`, `CustomerDetailDrawer.tsx`, `StaffRolesTab.tsx`, `InviteStaffModal.tsx`.
- [ ] **Bước 2:** Xây `ShopSettingsPage.tsx` với đủ 4 tab cấu hình `1A–8A` và preview màu nhấn cô lập qua `<TenantThemeScope>`.
- [ ] **Bước 3:** Cập nhật `dashboard.routes.tsx` trỏ 100% sang `src/features/dashboard/*`, kiểm tra không còn bất kỳ `DashboardSubpagePlaceholder` nào.
- [ ] **Bước 4:** Xóa hoàn toàn thư mục `frontend/src/features/shop-dashboard/`.

**Cổng kiểm chứng (`Gate RD-13`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi; `rg "shop-dashboard|DashboardSubpagePlaceholder" frontend/src` → 0 kết quả.
- Demo tay: Duyệt qua toàn bộ 7 mục trên Sidebar Dashboard → không còn 1 trang Placeholder nào.

---

### `RD-14` — Storefront Redesign (`StorefrontHomePage`, `ProductListPage`, `ProductDetailPage`) & Khóa Lỗ Hổng Lộ Đơn

- **Phụ thuộc:** `RD-03`, `RD-07`, `RD-10` | **Song hành BE:** Phase 3 & Phase 4 BE (`B05`, `B07`, `F03-01..04`)
- **Mục tiêu:** Sửa ngay lỗi lộ đơn của mọi khách trên `StorefrontLayout`, hợp nhất catalog 2 chế độ Thuê/Mua, và xây **Trang Chi Tiết Sản Phẩm (PDP) riêng biệt** chuẩn mobile-first dùng chung `domains/catalog` + `domains/rental` (tuyệt đối không import `features/dashboard`).

**Files:**
- Sửa:
  - `frontend/src/app/layouts/StorefrontLayout.tsx` — **XÓA bỏ đoạn đọc `storeState.orders` của toàn bộ khách khác trên Drawer Header**; thu gọn thành Header boutique thanh lịch + **Thanh điều hướng đáy 4 mục cho Mobile (`< 640px`)** (`Khám phá` · `Danh mục` · `Thử đồ` · `Đơn & Giỏ`, có `pb-[env(safe-area-inset-bottom)]`) bọc trong `<TenantThemeScope accentColor={shop.accentColor}>`.
  - `frontend/src/app/router/storefront.routes.tsx` — khai báo route `/shop/:slug`, `/shop/:slug/products`, `/shop/:slug/products/:productId` (giữ redirect `/shop/:slug/catalog` → `/shop/:slug/products`).
- Tạo mới trong `frontend/src/features/storefront/`:
  - `home/StorefrontHomePage.tsx` — Editorial Hero dùng `font-display`, 3–4 thẻ bộ sưu tập nổi bật, thanh cam kết quy trình vệ sinh hấp sấy & minh bạch cọc.
  - `catalog/ProductListPage.tsx` — bộ lọc **Ngày mặc dự kiến** ngay đầu trang + `SegmentedControl` (`Tất cả` · `Cho thuê` · `Mua sở hữu`) + lọc Dịp/Size/Giá + lưới `StorefrontProductCard` tỷ lệ ảnh `3:4` (nhãn rõ giá thuê/ngày và giá mua).
  - `catalog/ProductDetailPage.tsx` — trang `/shop/:slug/products/:productId`:
    - Trái: Thư viện ảnh lớn `3:4` + bảng số đo cm thực tế + danh sách **Phụ kiện đi kèm miễn phí (`7A`)**.
    - Phải (`RentVsBuyPanel.tsx`): `SegmentedControl` chuyển rạch ròi **`Thuê theo sự kiện`** vs **`Mua sở hữu`**.
      - Ở tab **Thuê**: chọn Size/Màu + Ngày Nhận/Trả → gọi báo giá `pricingApi.previewRentalQuote()` (dùng `AbortController` hủy request cũ) → hiển thị `MoneySummaryList` tách rõ: *Gói ngày rẻ nhất (`4A`)*, *Đặt trước 30%*, *Cọc hoàn lại*, *Tổng cần thanh toán*, và 2 nút: **`Đặt Giữ Chỗ Ngay`** & **`Đặt Lịch Thử Đồ (30s)`**.
      - Ở tab **Mua**: hiển thị tồn `SaleStock` khả dụng, giá bán, nút **`Thêm Vào Giỏ Mua`**.
    - Mobile: Thanh CTA cố định đáy hiện tổng tiền + nút hành động chính.
- Xóa:
  - File mồ côi `frontend/src/features/storefront/pages/StorefrontPage.tsx` (1.343 dòng) và 2 view cũ `StorefrontHomeView.tsx`, `StorefrontCatalogView.tsx`.

**Checklist từng bước:**
- [ ] **Bước 1:** Sửa `StorefrontLayout.tsx`: gỡ hoàn toàn `storeState.orders` khỏi Drawer, dựng Mobile Bottom Nav 4 mục có safe-area.
- [ ] **Bước 2:** Xây `StorefrontHomePage.tsx` & `ProductListPage.tsx` + `StorefrontProductCard.tsx`.
- [ ] **Bước 3:** Xây `ProductDetailPage.tsx` & `RentVsBuyPanel.tsx` với `AbortController` khi đổi ngày thuê và tách rõ `Thuê` vs `Mua`.
- [ ] **Bước 4:** Cập nhật `storefront.routes.tsx` và xóa `StorefrontPage.tsx` + 2 file `*View.tsx` cũ.

**Cổng kiểm chứng (`Gate RD-14`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi; `rg "features/dashboard" frontend/src/features/storefront` → **0 kết quả**.
- Demo tay ở khung `390×844` (Mobile): Mở `/shop/lua-vang` → xem danh sách lọc theo ngày → mở PDP `/shop/lua-vang/products/prod-1` → đổi qua lại tab `Thuê` / `Mua` mượt, Drawer góc trên không còn lộ đơn của khách khác.

---

### `RD-15` — `RentCheckoutPage` (Hold 2 Chặng `1A`), `FittingBookingPage` (`6A`) & `CustomerOrdersPage`

- **Phụ thuộc:** `RD-12`, `RD-14` | **Song hành BE:** Phase 5, 6, 7 BE (`F03-05`, `F03-06`, `F03-11`)
- **Mục tiêu:** Hoàn chỉnh trọn luồng đặt thuê minh bạch 2 chặng Hold (`1A`), đặt lịch thử đồ nhanh 30 giây không cần đăng nhập (`6A`), và trung tâm khách hàng theo dõi đơn/cọc/sự cố (`DISPUTED` `5A`).

**Files:**
- Tạo mới trong `frontend/src/features/storefront/booking/`:
  - `RentCheckoutPage.tsx` (`/shop/:slug/checkout/rent`) — bắt buộc đăng nhập `AppUser` (nếu chưa login lưu draft state vào `sessionStorage` rồi chuyển `/login?redirect=...`); tạo đơn với `Idempotency-Key` và hiển thị rõ 2 chặng:
    - **Chặng 1 (`AWAITING_TRANSFER`):** Đồng hồ đếm ngược `15:00` (`formatCountdownMs`), thông tin STK + nội dung CK chính xác, nút `Gia hạn +15 phút (1 lần)`, ô nhập mã giao dịch / upload biên lai + nút chính **`Tôi Đã Chuyển Khoản`**.
    - **Chặng 2 (`AWAITING_VERIFICATION`):** Hộp trạng thái xanh dương *"Đã ghi nhận báo chuyển khoản — Mã QR được bảo lưu chờ cửa hàng đối soát đến [giờ hạn theo lịch mở cửa shop `1A`]"*.
    - Nếu đơn đoàn (`> auto_hold_max_items`): hiện màn hình *"Đã tiếp nhận yêu cầu đơn đoàn (`PENDING_REVIEW`) — Nhân viên sẽ gọi tư vấn & giữ bộ QR cho bạn"*.
  - `FittingBookingPage.tsx` (`/shop/:slug/fitting`) — đặt lịch thử nhanh 30s không bắt login (`6A`): chọn mẫu muốn thử (tối đa 3–5 mẫu), chọn ngày & khung giờ 30p còn ghế trống, nhập Tên + SĐT, ghi rõ *"Lịch thử giữ phòng thử 30 phút, không giữ mã QR"*.
- Tạo mới trong `frontend/src/features/storefront/customer-orders/`:
  - `CustomerOrdersPage.tsx` (`/account/orders`) & `CustomerOrderDetailPage.tsx` (`/account/orders/:orderId`) — theo dõi tiến độ đơn thuê/mua, sao kê minh bạch khoản cọc đang giữ, xem biên bản sự cố kèm nút **`Gửi phản hồi / Khiếu nại (DISPUTED)`** (`5A`), và tab `Danh sách chờ (Waitlist)`.

**Checklist từng bước:**
- [ ] **Bước 1:** Xây `RentCheckoutPage.tsx` đủ 2 chặng Hold (`1A`) + gia hạn 1 lần + nhánh đơn đoàn (`2A`).
- [ ] **Bước 2:** Xây `FittingBookingPage.tsx` hoạt động ở chế độ ẩn danh không cần mật khẩu (`6A`).
- [ ] **Bước 3:** Xây `CustomerOrdersPage.tsx` & `CustomerOrderDetailPage.tsx` (kèm sao kê cọc và nút phản hồi sự cố `DISPUTED`).
- [ ] **Bước 4:** Gắn route vào `storefront.routes.tsx` và `AppRouter.tsx` (`/account/orders`).

**Cổng kiểm chứng (`Gate RD-15`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi.
- Demo tay:
  1. Đặt thuê 1 mẫu váy → thấy đồng hồ đếm ngược 15p → bấm gia hạn +15p → nhập mã GD bấm *"Tôi đã chuyển khoản"* → chuyển sang Chặng 2 bảo lưu QR.
  2. Chưa đăng nhập mở `/shop/lua-vang/fitting` → nhập Tên + SĐT đặt lịch thử thành công.
  3. Mở `/account/orders` xem sao kê cọc và lịch sử đơn.

---

### `RD-16` — `domains/sales` (Bán & Đổi Size `6A`), Redesign `MarketingHomePage` & Hoàn Thiện `PlatformAdmin`

- **Phụ thuộc:** `RD-08`, `RD-14` | **Song hành BE:** Phase 2, 8, 9 BE (`B04`, `B11`, `F02-16`, `F03-07..10`, `F04-01..07`)
- **Mục tiêu:** Khép kín mảnh ghép Bán hàng (`domains/sales`, giỏ mua cô lập theo `:slug`, đổi size giữ giá `6A`), nâng cấp trang chủ B2B SaaS `/` thống nhất thương hiệu, hoàn thiện toàn bộ 6 trang của `/platform/*`, và dọn sạch các file/shim tương thích cũ.

**Files:**
- Tạo mới trong `frontend/src/domains/sales/`:
  - `sales.types.ts`, `sales.api.ts`, `saleCart.store.ts` (lưu giỏ mua tách biệt theo từng `shopSlug`), `index.ts`.
- Tạo mới trong `frontend/src/features/storefront/cart-sales/`:
  - `SaleCartDrawer.tsx` (gắn vào icon Giỏ mua của `StorefrontLayout`) & `SaleCheckoutPage.tsx` (`/shop/:slug/checkout/buy` — hold 30p theo `1A`, phí ship cố định & ngưỡng freeship `S6A`).
- Tạo mới trong `frontend/src/features/dashboard/orders/`:
  - `SaleOrdersTab.tsx` & `SaleExchangeModal.tsx` — xử lý đơn bán, xác minh thanh toán, và luồng **Đổi size/màu giữ giá khuyến mãi cũ (`SaleReturn` + `Replacement SaleOrder` `6A`)**.
- Sửa / Redesign:
  - `frontend/src/app/layouts/MarketingLayout.tsx` & `frontend/src/features/marketing/pages/MarketingHomePage.tsx` — chuẩn B2B SaaS bán phần mềm cho chủ tiệm (Hero rõ giá trị + ảnh/preview UI Dashboard thực tế + 3 trụ cột QR/Hold 2 chặng/Sổ cái Cọc + Bảng giá Trial/Starter/Growth + 1 CTA chính `Dùng thử 14 ngày`; thêm menu Mobile thật cho Header).
  - `frontend/src/features/platform/{PlatformOverviewPage,TenantsPage,PlansPage,SubscriptionsPage,InvoicesPage,OutboxSystemPage}.tsx` — thay toàn bộ 5 `PlatformSubpagePlaceholder` bằng màn hình thật nối API Phase 2/9 (xóa mọi `alert()` giả).
- Dọn dẹp cuối cùng:
  - Kiểm tra và xóa shim `frontend/src/shared/components/ui/index.ts`, `frontend/src/shared/demo/demo-store.ts`, `frontend/src/shared/api/*` sau khi toàn bộ import đã chuyển hẳn sang `@/shared/ui`, `@/shared/http`, `@/domains/*`, `@/devtools/*`.

**Checklist từng bước:**
- [ ] **Bước 1:** Dựng `src/domains/sales/*` + `SaleCartDrawer.tsx` + `SaleCheckoutPage.tsx` (cách ly theo `shopSlug`).
- [ ] **Bước 2:** Xây `SaleOrdersTab.tsx` & `SaleExchangeModal.tsx` (hỗ trợ kế thừa giá `unit_price_snapshot` & cấn trừ hoàn tiền `6A`).
- [ ] **Bước 3:** Redesign `MarketingLayout` (có menu Mobile) & `MarketingHomePage` theo định vị B2B SaaS.
- [ ] **Bước 4:** Hoàn thiện 6 `*Page.tsx` trong `src/features/platform/`, xóa `PlatformSubpagePlaceholder` và toàn bộ nút `alert()`.
- [ ] **Bước 5:** Chạy `rg` rà soát 3 luật phụ thuộc 5 tầng và gỡ bỏ các file shim cũ.

**Cổng kiểm chứng (`Gate RD-16`):**
- Lệnh: `npm --prefix frontend run typecheck && npm --prefix frontend run build` → 0 lỗi, 0 cảnh báo chunk `> 500 kB`.
- Kiểm tra kiến trúc bằng `rg`:
  - `rg "features/dashboard" frontend/src/features/storefront` → 0 kết quả.
  - `rg "devtools/demo-store" frontend/src/features` → 0 kết quả (chỉ `domains/*` được fallback).
  - `rg "alert\(" frontend/src` → 0 kết quả.
- Demo tay: Test trọn 4 cổng (`/`, `/shop/:slug`, `/dashboard/:shopSlug`, `/platform`) ở cả Desktop `1440px` và Mobile `390px`.

---

## 6. Quy Trình Thực Thi Mỗi Khi Bắt Đầu 1 Task `RD-xx`

1. Đọc lại đúng mục `RD-xx` trong tài liệu này và kiểm tra phần `Consumes / Produces`.
2. Nếu là Task từ `RD-07` trở đi, kiểm tra nhanh Controller Backend tương ứng trong `backend/` để khớp DTO field name 100%.
3. Code gọn từng file theo checklist (`- [ ]`), giữ mỗi file `< 350 dòng`, không dùng HEX thô.
4. Chạy `npm --prefix frontend run typecheck && npm --prefix frontend run build` và thực hiện kịch bản Demo tay của Gate đó.
5. Đánh dấu xong trong bảng tiến độ mục 4 và **cập nhật `.agents/memory/PROJECT_STATE.md`** trước khi chuyển sang Task tiếp theo.
