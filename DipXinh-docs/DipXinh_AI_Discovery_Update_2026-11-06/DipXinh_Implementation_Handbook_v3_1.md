# DịpXinh — Development Implementation Handbook v3.1 (Kèm Override Lean MVP 06/12/2026)

> **⚠️ OVERRIDE QUAN TRỌNG (06/12/2026 — CHỐT CẮT GỌN LEAN MVP, BỎ QR):** Chủ dự án đã phê duyệt thu gọn ~60% phạm vi triển khai: **(1) Bỏ hoàn toàn định danh/in/quét mã QR từng chiếc (`RentalUnit`)**, chuyển sang quản lý tồn thuê theo **Số lượng Biến thể (`rental_stock`) × Khoảng ngày thuê (+ đệm giặt 24h)**; **(2) Định giá trực tiếp trên biến thể**, bỏ engine mùa cao điểm/gói 1-3-5/Waitlist/`PENDING_REVIEW`; **(3) Giao – Trả & Tất toán tiền cọc 1 bước trên đơn**, bỏ `ReturnBatch` đa đợt, bỏ phân hệ `Alteration` & `DeliveryTask`, bỏ `DISPUTED` nhiều vòng; **(4) Giữ Lịch hẹn thử đồ (`Fitting`) có hiển thị các khung giờ trống theo sức chứa để khách chọn**; **(5) Giữ Bán hàng cơ bản** và **3 Role cố định (`OWNER`, `MANAGER`, `STAFF`)**. **Kế hoạch thực thi chính thức hiện hành nằm tại `Codex-plans/DipXinh_Phased_BE_FE_Implementation_Plan.md` (8 Phase) và `Codex-plans/DipXinh_Frontend_Redesign_Implementation_Plan.md` (`RD-01 → RD-12`).** Tài liệu Handbook 303-task dưới đây chỉ giữ lại để tham khảo lịch sử thiết kế chi tiết khi cần.

> **Đã khóa chuẩn trình bày:** Markdown là **hướng dẫn thực hiện** (không chứa checkbox, tỷ lệ hay Status); Excel là **nguồn duy nhất quản lý tiến độ và nghiệm thu**. Mã Task ID giữ nguyên từ B01. **B00 đã tách thành bước pre-development**, không nằm trong backlog code.
> **Cơ sở:** đặc tả nghiệp vụ v1.1, Mermaid ERD v1.1, SQL starter v1.1, bản hướng dẫn v1.1 và các lựa chọn scope gần nhất của chủ dự án. Phần đường dẫn/class bên dưới là **gợi ý thiết kế** khi chưa có code; luật nghiệp vụ/DoD là **bắt buộc**. Một số chính sách được cấu hình, không hardcode khi chưa chốt tham số triển khai.
> **Lưu ý tính trung thực:** tài liệu lập kế hoạch không có nghĩa source/migrations/API/test đã tồn tại hoặc đã pass. SQL starter không phải migration production hoàn chỉnh; mô hình SaleOrder cần thêm migration riêng.

> **Bổ sung 06/11/2026 – A02 Smart Outfit Discovery:** 10 task mới `A02-01..10` thuộc P2/POST-LAUNCH sau `R02-10`. 293 task gốc và 74 quyết định Core không đổi. Chỉ thêm scope mới, chưa hoàn thành task nào. Python FastAPI là service phân tích intent/tìm kiếm, Java vẫn giữ quyền tenant, pricing, booking và inventory. AI POC bằng dữ liệu giả có thể làm sớm để học, không tính vào gate phát hành hoặc Verified.
> **Hiệu chỉnh nghiệp vụ 04/12/2026 (1A–8A):** Đã bổ sung và làm rõ 8 quy tắc vận hành thực tế cho cửa hàng Việt Nam (Hold 2 chặng theo giờ làm việc shop, ngưỡng Hybrid + `STAFF_REVIEW_HOLD`, hủy No-Show quá `pickup_no_show_hours`, chế độ ngày thuê `ROLLING_24H`/`CALENDAR_SLOT` + 60p ân hạn trả trễ, phong tỏa `open_incident_exposure` trong số dư cọc khả hoàn + chốt `DISPUTED` + trần/override cọc đoàn, đồng bộ `customer_profiles` cho Walk-in/SaleOrder + đặt Fitting nhanh bằng SĐT + đơn đổi giữ giá snapshot, tách checklist phụ kiện đi kèm khỏi quota QR, lùi `block_start_at` khi có `Alteration` + migration tiến `V10+` đồng bộ lệch `V1–V9`). Giữ nguyên 303 Task ID.

## 1. Quy tắc sử dụng và nghiệm thu

1. Chọn mã `Task ID` trong Excel `Tasks`; tìm đúng heading trong file Markdown. Đọc **ngữ cảnh → artifacts → contracts → logic → lỗi/edge → tests → Done**.
2. `TASK DONE` chỉ khi implementation thực có bằng chứng; code chạy chưa đủ nếu yêu cầu integration/concurrency chưa kiểm. Ghi link commit và kết quả trong Excel, tuyệt đối không tick tại Markdown.
3. Mỗi task nói rõ thứ **bắt buộc** và thứ **gợi ý**. Đường dẫn/class là ví dụ theo architecture đề xuất, có thể thay tương đương nếu cập nhật thống nhất contract. Không tạo boilerplate không có mục đích.
4. Việc có phụ thuộc từ task khác cần ghi ở Excel; bugfix hoặc thay đổi đã phê duyệt phải gắn Task ID/Test ID. Chỉ 1–2 task `In Progress` cùng lúc.
5. Khi cần test database concurrency, phải dùng PostgreSQL/Testcontainers, không dùng H2 để chứng minh GiST, row locks, ledger.

### Mẫu Done thống nhất

- **Build/behavior:** Các thành phần cần tạo/sửa tồn tại, triển khai luồng chính và edge case cụ thể.
- **Security/data:** Đúng tenant/permission, migration, transaction, money/time, idempotency khi liên quan.
- **Verification:** Test khả thi ở phạm vi task chạy xanh và lưu pass evidence; test liên phase chưa chạy phải ghi blocker/dependency, không tự đánh dấu pass.
- **Traceability:** Commit + test ID + tài liệu contract/sơ đồ khi tác động API hoặc schema; Excel có `Evidence`, `Actual Hours`, `Test Status` tương ứng.

### Kiến trúc tham chiếu khi triển khai

**Backend:** Java 21/Spring Boot, PostgreSQL, Flyway, Modular Monolith; package theo module, nội bộ `web/application/domain/infrastructure`, facade/contract public; JPA cho CRUD, SQL/JDBC cho case database đặc thù. Tránh overengineering cho CRUD đơn giản. **Frontend:** React/TypeScript/Vite một SPA, feature-first + layouts storefront/dashboard/admin, TanStack Query, Zod, OpenAPI types, access token memory và refresh cookie. **Infra:** Docker Compose, Nginx, HTTPS, transactional outbox duy nhất.

**Cần xác nhận khi khóa kiến trúc FE:** SEO/indexing của storefront trong V1. SPA là giả định cho pilot theo link shop; nếu SEO Google là kênh bắt buộc ngay V1, cần ADR về prerender/SSR trước khi code F01.


## 2. SCOPE LOCK — 74 quyết định nghiệp vụ/kiến trúc đã được chủ dự án xác nhận (20/10/2026)

**Phạm vi xác nhận:** 74 lựa chọn `S,R,F,X,T,P,O,N,I,Z` trong bảng dưới đây là **business/design decisions**, không phải code hoặc integration test đã xong. Kể từ bản này, các câu như “chưa chốt TTL”, “chưa quyết định sale checkout”, “FE chỉ sau B13” trong baseline cũ **không còn giá trị**. Với giá SaaS, ngưỡng hoàn cọc theo shop, email/object storage provider và retention ngoài mặc định đã chọn, ghi rõ **configurable/chọn ở phase triển khai**, không gán số hoặc vendor khi chưa có bằng chứng.

**Các nguyên tắc không thay đổi:** multi-tenant shared PostgreSQL; shop path `/shop/{slug}`; serialized rental QR vs aggregated sale stock; atomic exclusion GiST; hybrid rental booking; EC1.1/EC2/EC3; không tích hợp auto gateway, marketplace hay AI trong Core MVP. V1 có full cart + SaleOrder riêng RentalOrder; thanh toán cash/bank thủ công với xác minh. AI Try-On sau pilot, privacy/legal due diligence riêng.

| Mã chốt | Quy tắc cuối cùng (policy default được cấu hình nơi cần thiết) | Task/phạm vi |
|---|---|---|
| `S1B` | Giá bán theo variant; hỗ trợ khuyến mãi theo khoảng thời gian; chưa có coupon bắt buộc. | `B05/B07/B11/F03` |
| `S2A` | Checkout online giữ stock 2 chặng (1A): `AWAITING_TRANSFER` 30 phút để khách báo chuyển khoản (kèm mã GD/ảnh) → chuyển `AWAITING_VERIFICATION` theo giờ làm việc shop chờ đối soát sao kê; thanh toán tại shop dùng cho đơn trực tiếp tại quầy (Walk-in/POS). | `B11/F03/F02` |
| `S3A` | Khách tự hủy khi chưa thanh toán; đã verified cần nhân viên duyệt trước bàn giao; sau bàn giao theo return. | `B11/B10/F03` |
| `S4A` | Thời hạn trả hàng mặc định 7 ngày sau khi khách nhận; shop cấu hình; QC trước khi hoàn tiền/nhập tồn. | `B11/F03` |
| `S5A` | Cho phép trả một phần; đổi size/màu qua `SaleReturn` + `Replacement SaleOrder`, cho phép Staff tạo đơn đổi kế thừa `unit_price_snapshot` khuyến mãi cũ và cấn trừ tiền hoàn trực tiếp (6A). | `B11/F03/F02` |
| `S6A` | Shop cấu hình phí giao hàng cố định và ngưỡng miễn phí vận chuyển. | `B11/B03/F03` |
| `R1B` | Cho phép đặt thuê trước tối đa 180 ngày. | `B08/F03` |
| `R2A` | Hybrid booking (2A): cấu hình ngưỡng rõ (`auto_hold_max_items` mặc định ≤5 món, không sửa đồ phức tạp) để tự tạo `HELD` + cọc 30%; ca đoàn/phức tạp vào `PENDING_REVIEW` (chưa giữ QR lúc khách gửi, nhưng Staff có nút `STAFF_REVIEW_HOLD` giữ tạm 60–120 phút khi tư vấn). | `B08/F02/F03` |
| `R3A` | Rental hold 2 chặng (1A): chặng `AWAITING_TRANSFER` 15 phút (tối đa +1 lần 15 phút) để khách báo đã chuyển khoản → sang `AWAITING_VERIFICATION` theo giờ mở cửa shop (mặc định 2–4h trong ca, hoặc neo tới giờ mở ca + 2h nếu ngoài giờ; khóa giữ chỗ nếu báo khống quá ngưỡng). | `B08` |
| `R4A` | Hỗ trợ shop chọn mode tính ngày `ROLLING_24H` hoặc `CALENDAR_SLOT` (4A); tự chọn gói thuê hợp lệ tổng giá thấp nhất trong 1/3/5 ngày; hiển thị và lưu snapshot. | `B07/F03` |
| `R5A` | Giá mùa cao điểm dùng hệ số theo khoảng thời gian do shop cấu hình; có ưu tiên rõ và snapshot. | `B07` |
| `R6A` | Buffer hậu trả mặc định 24 giờ/shop, override theo trang phục; khi có `Alteration` lùi thêm `block_start_at = pickup_at - pre_pickup_buffer` (8A); release sớm chỉ qua QC, không xâm phạm quyền thuê. | `B06/B07/B09` |
| `R7A` | Ngưỡng mặc định 48 giờ trước pickup để yêu cầu hủy/đổi; policy theo shop được snapshot. | `B07/B08/B10` |
| `F1A` | Hủy thuê trước ≥48 giờ miễn phí hủy; hoàn tiền thuê đã thu và cọc đủ điều kiện, ngoại trừ dịch vụ đã thực hiện và đã công bố. | `B07/B10` |
| `F2A` | Staff lập biên bản/đề xuất phí sự cố; Manager hoặc Owner chốt phí mới thành nghĩa vụ. | `B09/B10` |
| `F3A` | Staff yêu cầu hoàn cọc sớm; Manager trong ngưỡng Owner cấu hình, trên ngưỡng Owner duyệt; có reason/ledger guard. | `B10` |
| `F4A` | Mặc định xử lý hoàn cọc trong 48 giờ kể từ khi toàn bộ đồ đã trả, QC đạt và nghĩa vụ đủ điều kiện quyết toán; shop cấu hình. | `B10/B12` |
| `F5A` | Hoàn chuyển khoản hoặc tiền mặt tại shop, lưu bằng chứng, chỉ đánh dấu completed sau xác minh. | `B10` |
| `F6A` | Phí sự cố bị phản đối vào trạng thái `DISPUTED` (5A, mở rộng qua migration `V10+`), không tự khấu trừ nhưng phong tỏa tương ứng trong `open_incident_exposure`; chỉ hoàn phần cọc sạch không tranh chấp; sau thương lượng trực tiếp Owner/Manager chốt `SETTLED` hoặc `WAIVED` để đóng sổ quỹ. | `B09/B10` |
| `X1C` | Ngưỡng tiền Manager duyệt hoàn cọc sớm do Owner cấu hình; khi chưa cấu hình chỉ Owner được duyệt. | `B03/B10` |
| `X2A` | Khuyến mãi bán không cộng dồn; chọn chương trình hợp lệ tạo giá thấp nhất. | `B07/B11` |
| `X3A` | Giá sale snapshot tại checkout, có hiệu lực trong stock hold 30 phút; checkout mới sau expiry phải tính lại. | `B11` |
| `X4A` | Thanh toán sau hold hết hạn không xác nhận tự động; staff đối soát và kiểm tra stock giao dịch, nếu còn tạo booking/reservation hợp lệ, nếu hết hoàn tiền/đề xuất. | `B10/B11` |
| `X5A` | Trả một phần SaleOrder được QC trước quyết định restock và refund; không hoàn/nhập tồn tự động chỉ vì đã nhận hàng. | `B11` |
| `X6A` | Window trả hàng 7 ngày tính từ xác nhận khách đã nhận hàng. | `B11` |
| `X7A` | Hủy trước khi giao và hợp lệ hoàn phí giao; sau giao xử lý theo trách nhiệm shop/chính sách và pháp luật. | `B11/B10` |
| `X8A` | Hủy SaleOrder chưa thanh toán giải phóng stock reservation ngay, chính xác một lần trong transaction. | `B11` |
| `T1A` | Trial kết thúc: khóa tạo nghiệp vụ mới, vẫn cho xử lý đơn cũ, returns/refunds, lịch sử, nâng gói. | `B04` |
| `T2B` | Paid plan hết hạn có grace period 3 ngày, sau đó giới hạn tạo mới, vẫn bảo đảm nghĩa vụ cũ. | `B04` |
| `T3A` | Quota staff = Owner/Manager/Staff active trong `shop_memberships` + lời mời còn hiệu lực trong bảng `shop_invitations` (8A); không tính Customer/SystemAdmin. | `B03/B04` |
| `T4A` | Quota QR tính mọi `RentalUnit` trang phục chính chưa retired (gồm đang giặt/bảo trì); phụ kiện đi kèm mặc định quản lý theo checklist trên Product/Variant, không đốt quota QR (7A). | `B04/B06` |
| `T5A` | Hạ gói vượt quota vẫn giữ dữ liệu và đơn cũ, chỉ chặn tạo resource mới khi vượt. | `B04` |
| `T6A` | Nâng gói đủ điều kiện có hiệu lực ngay; hạ gói từ kỳ tiếp theo. | `B04` |
| `T7A` | Owner yêu cầu thay gói, SystemAdmin hỗ trợ có audit. | `B03/B04/F04` |
| `T8A` | Pilot chưa thu phí SaaS; giá gói cấu hình và subscription flows được kiểm thử. | `B04/R02` |
| `P1A` | Role nền Owner/Manager/Staff; Owner bật/tắt permission trong danh mục được phép, không cấp Owner-only. | `B03` |
| `P2A` | Owner quản lý nhân viên; Manager chỉ mời/vô hiệu hóa Staff nếu được Owner cấp quyền, không tăng quyền chính mình. | `B03` |
| `P3A` | Mỗi shop có một primary Owner; transfer cần re-auth Owner cũ, consent người nhận và audit. | `B03` |
| `P4A` | Staff có payment.verify có thể xác minh tiền mặt/chuyển khoản thông thường; quyền refund/incident tách. | `B03/B10` |
| `P5A` | Storefront/product/availability công khai; khách tự đặt thuê/mua online trên Storefront phải đăng nhập `AppUser`; riêng đặt lịch `Fitting` trên Storefront cho phép đặt nhanh bằng Tên + SĐT (rate-limit chống spam); đơn tại quầy Walk-in/Zalo do Staff tạo qua `customer_profiles` không bắt buộc `AppUser` (6A). | `B02/B08/B09/B11/F03/F02` |
| `P6A` | Thu hồi quyền staff nghỉ việc ngay; giữ audit và chuyển task còn mở vào hàng đợi phân công lại. | `B03/B09` |
| `P7A` | Owner có thể đổi shop slug; alias + redirect, slug cũ không được shop khác sử dụng. | `B03/F03` |
| `P8A` | Suspend shop chặn nghiệp vụ mới nhưng staff có quyền vẫn thực hiện cam kết cũ/return/refund; security quarantine ngoại lệ. | `B03/B04/B10` |
| `O1A` | Fitting mặc định 30 phút (đồng bộ default DB qua migration `V10+` — 8A), shop cấu hình 30/45/60 phút; lịch fitting không tự giữ QR. | `B09` |
| `O2A` | No-show fitting sau 15 phút theo policy shop, giải phóng sức chứa fitting, không tự release rental allocation. | `B09/B12` |
| `O3A` | Khách nhận thuê trễ không bị cron tự hủy ngầm; nhưng quá `pickup_at + pickup_no_show_hours` (mặc định 4–6h cấu hình theo shop & snapshot — 3A) mà khách không liên hệ/dời lịch, Manager/Owner có quyền bấm `CANCEL_NO_SHOW` (có log liên hệ), xử lý advance theo `Z4A` và giải phóng QR ngay. | `B08/B09/B10` |
| `O4A` | Handover phải quét từng QR trang phục chính, tick xác nhận checklist phụ kiện đi kèm (`included_accessories` — 7A), ghi actor/time/method và xác nhận khách; ảnh chỉ khi shop cấu hình hoặc ngoại lệ. | `B09` |
| `O5A` | Giao hàng thất bại tạo DELIVERY_FAILED + bằng chứng/lý do; staff lên lịch lại hoặc nhận tại shop, không auto cancel. | `B09` |
| `O6A` | QC trả thuê mặc định hoàn tất trong 24 giờ từ shop nhận hàng (cấu hình); không auto READY theo deadline. | `B09` |
| `O7A` | Staff atomic reassign QR cùng variant sau kiểm tra điều kiện/QC/slot; khác variant cần khách đồng ý, không auto cancel. | `B08/B09` |
| `O8A` | Staff có quyền xử lý alterations thường, ca phức tạp Manager duyệt; khi có `Alteration` tự lùi `block_start_at = pickup_at - pre_pickup_buffer` (mặc định 12–24h), khi trả nếu `needs_restoration = true` giữ `unit_unavailability(ALTERATION)` tới khi tháo chỉ & QC đạt (8A). | `B08/B09` |
| `N1A` | Email/in-app cho sự kiện nghiệp vụ thiết yếu, cảnh báo nội bộ tới staff có quyền. | `B12` |
| `N2A` | Nhắc pickup/return trước 24 giờ, cảnh báo quá hạn trả sau 2 giờ; không gửi cho cancelled/completed. | `B09/B12` |
| `N3A` | Waitlist thông báo đồng thời các khách phù hợp, không auto reserve; booking hợp lệ cạnh tranh an toàn. | `B08/B12` |
| `N4A` | Khách tùy chỉnh email nhắc không thiết yếu; thông báo giao dịch thiết yếu theo nghĩa vụ/điều khoản vẫn gửi/hiện. | `B12` |
| `N5A` | Retry email tối đa 5 lần với exponential backoff, dedupe/idempotency; sau thất bại mark FAILED và cảnh báo. | `B12` |
| `N6A` | Ảnh sản phẩm publish có thể public; ảnh khách/bằng chứng giao nhận/sự cố/refund private qua token ngắn. | `B05/B09/B10` |
| `N7A` | Retention theo loại dữ liệu; xóa tạm tự động; xử lý yêu cầu xóa nếu hợp pháp; chứng từ bắt buộc được lưu riêng. | `B05/B12/R01` |
| `N8A` | Owner/Manager nhận cảnh báo vận hành quan trọng có lọc/gom tránh spam; không rò dữ liệu cho platform admin. | `B12/F02` |
| `I1A` | React/TS/Vite SPA và prerender các trang storefront công khai cần Google indexing, dashboard không yêu cầu SEO. | `F01/F03` |
| `I2A` | Object storage S3-compatible qua abstraction, provider chưa chọn, media public/private theo phân loại. | `B05/R01` |
| `I3B` | Trần ngân sách VPS dự kiến 300.000–600.000 VND/tháng, chưa gồm phí bổ sung chưa báo giá. | `R01` |
| `I4A` | Backup PostgreSQL nightly mã hóa, ngoài VPS; 7 daily+4 weekly; thử restore định kỳ. | `R01` |
| `I5A` | Transactional email provider SMTP/API, verify domain, provider cụ thể chọn khi tích hợp. | `B12/R01` |
| `I6A` | Bằng chứng giao nhận/sự cố giữ mặc định 12 tháng sau khi kết thúc vụ việc nếu không có hold pháp lý/tranh chấp. | `B09/B12/R01` |
| `I7A` | Pilot sau gate nghiệm thu BE/FE/security/data; không khóa ngày phát hành. | `F05/R01/R02` |
| `Z1A` | Xác nhận thuê sau khi verify advance mặc định 30% tiền thuê (shop cấu hình, có thể cấu hình tỷ lệ cao hơn cho đơn cận ngày/lễ); phần còn lại + cọc hoàn tất trước handover. | `B07/B08/B10` |
| `Z2A` | Khách báo chuyển khoản trong hạn chặng 1 được giữ chỗ ở `AWAITING_VERIFICATION` chờ đối soát (1A); tiền tới sau khi hold đã thực sự `EXPIRED` không tự xác nhận mà phải đối soát & xét lại QR trong transaction mới. | `B08/B10` |
| `Z3A` | Cọc thuê theo variant/QR do shop cấu hình, nhiều món cộng cọc; combo hoặc đơn thuê nhóm áp trần cọc cấu hình hoặc Manager/Owner thực hiện `DEPOSIT_OVERRIDE` có lý do + audit (5A); snapshot. | `B07/B10` |
| `Z4A` | Hủy thuê dưới 48h hoặc hủy `CANCEL_NO_SHOW` quá `pickup_no_show_hours` (3A) tính theo biểu phí đã công bố theo mốc thời gian và snapshot; không tự áp tỷ lệ 50%. | `B07/B10` |
| `Z5A` | Đổi ngày thuê phải revalidate QR/time/price, transaction; thất bại giữ nguyên booking. | `B07/B08` |
| `Z6A` | Trả thuê trễ có khoảng ân hạn `late_return_grace_minutes` (mặc định 60 phút, shop cấu hình — 4A); vượt ân hạn tính theo block 24h làm tròn lên theo đơn giá ngày thêm đã snapshot; Manager/Owner được `WAIVE` có lý do; không tính trùng phí. | `B07/B09/B10` |
| `Z7A` | Giá thuê dựa `pickup_at → return_due_at` theo mode `ROLLING_24H` hoặc `CALENDAR_SLOT` của shop (4A); ngày sự kiện chỉ metadata; buffer trước/sau không tự cộng tiền thuê. | `B07/B08` |
| `Z8A` | Đơn nhóm/combo có thể thay đổi/hủy một số items trước handover sau khi reprice/reallocate/deposit check; sau handover partial return. | `B08/B09/B10` |

**Các bất biến về tiền và thời gian cần giữ khi thiết kế:**
- `Z1A`: **advance payment ≠ refundable security deposit**. Advance mặc định 30% **giá thuê** đã được xác minh để booking đủ điều kiện confirm; phần tiền thuê còn lại và security deposit phải verified trước handover. Mọi cash/bank verification có reference/audit/idempotency.
- `Z2A`, `X4A` và `1A`: Hold giữ chỗ chạy 2 chặng (`AWAITING_TRANSFER` 15p thuê / 30p bán để khách báo chuyển khoản → `AWAITING_VERIFICATION` theo giờ làm việc shop để nhân viên đối soát sao kê, có chặn spam báo khống). Chỉ khi hold đã thực sự `EXPIRED` mà tiền mới đến thì mới cấm hồi sinh hold cũ, bắt buộc đối soát và kiểm tra availability bằng giao dịch mới.
- `R4A`,`R5A`,`Z6A`,`Z7A` và `4A`: shop chọn `ROLLING_24H` hoặc `CALENDAR_SLOT`; server chọn cheapest eligible package 1/3/5 ngày, áp seasonal multiplier rõ ưu tiên; phí vượt ngày chỉ tính sau `late_return_grace_minutes` (mặc định 60 phút) theo block 24h làm tròn lên (Manager/Owner có quyền `WAIVE` có lý do); buffer quản lý vật lý trước/sau **không tự tính tiền**. Snapshot chính sách và đơn giá trước lúc khách xác nhận.
- `S1B`,`X2A`,`X3A`: giá bán theo variant + scheduled promotions; nếu nhiều chương trình hợp lệ chọn **giá cuối cùng thấp nhất, không cộng dồn**; snapshot lúc checkout.
- `S4A`,`S5A`,`X5A`,`X6A` và `6A`: trả hàng bán trong 7 ngày từ **actual handover** mặc định, có partial returns, QC trước khi restock/refund; đổi variant = `SaleReturn` + `Replacement SaleOrder` (hỗ trợ kế thừa `unit_price_snapshot` cũ khi đổi ngang mẫu và cấn trừ tiền hoàn). `SaleOrder` dùng chung `customer_profiles` (`user_id` nullable) để phục vụ cả khách đăng nhập trên Storefront và khách Walk-in/POS tại quầy.
- `F1A`,`R7A`,`Z4A`,`O3A` và `3A`: trước mốc pickup 48h miễn phí hủy thuê mặc định; hủy trễ hoặc Manager/Owner bấm `CANCEL_NO_SHOW` sau `pickup_at + pickup_no_show_hours` (có log liên hệ) dùng **bảng phí đã công bố, snapshot**, giải phóng QR ngay.
- `F2A`,`F3A`,`F6A`,`X1C`,`Z3A` và `5A`: staff chỉ đề xuất incident fee/early refund; Manager/Owner final charge approval; công thức khả hoàn bắt buộc trừ thêm `open_incident_exposure = SUM(COALESCE(final_fee, proposed_fee))` của mọi sự cố chưa đóng (`REPORTED`/`PENDING_SETTLEMENT`/`DISPUTED`); sự cố `DISPUTED` được chốt cuối bởi Owner/Manager sau thương lượng (`SETTLED`/`WAIVED`); hỗ trợ trần cọc đơn đoàn và `DEPOSIT_OVERRIDE` có lý do + audit.
- `T1A`,`T2B`,`P8A`,`T3A`,`T4A` và `7A`,`8A`: expired trial hoặc subscription sau **paid grace period 3 ngày** chặn **nghiệp vụ tạo mới**, bảo toàn xử lý đơn cũ; quota staff tính qua `shop_memberships` active + `shop_invitations` còn hạn; quota QR chỉ tính trang phục chính gắn `RentalUnit` (phụ kiện đi kèm mặc định kiểm theo checklist `included_accessories`); có `Alteration` thì lùi `block_start_at = pickup_at - pre_pickup_buffer`; đồng bộ các điểm lệch `V1–V9` qua migration tiến `V10+`.
- `O2A`,`O6A`,`R6A`: **no-show fitting** chỉ giải phóng fitting capacity, không giải phóng QR; QC SLA mặc định 24h và readiness buffer 24h là hai điều kiện khác nhau, không tự READY khi tới hạn.
- `N3A`,`N5A`,`N6A`,`I6A`: notify-only waitlist không auto hold; outbox retry tối đa 5 **lần thử lại sau lần đầu** với backoff/dedupe; public published product photos còn private evidence; chứng cứ giao nhận/sự cố mặc định 12 tháng sau khi đóng case khi không có legal hold.

## 3. PHƯƠNG PHÁP PHÁT TRIỂN MỚI — BACKEND SCAFFOLD → VERTICAL SLICES BE + FE

**Quyết định mới của chủ dự án:** KHÔNG chờ backend B13 hoàn tất mới làm frontend. Trước hết hoàn thiện **khung backend B01** (app khởi động, DB/Flyway, security skeleton, local OpenAPI, CI/test fixtures), sau đó triển khai khung **F01** (React/TS/Vite, theme, layouts, typed client, CI) trong khi tiếp tục xây B02 và B03. Các màn hình F02/F03/F04 được làm **ngay sau khi BE API liên quan có hợp đồng ổn định**, không đợi toàn bộ phase backend/F02 xong.

### 3.1. Luồng làm việc chuẩn mỗi tính năng

1. **BE nhỏ:** chốt use case + OpenAPI request/response/errors/permission + migration version mới nếu cần; viết test service/API/DB.
2. **FE cùng tính năng:** tạo UI, form, validation, loading/empty/error states, permission guard; dùng fixture/mock chỉ trong thời gian API chưa sẵn sàng.
3. **Tích hợp ngay:** gọi local API thật trên PostgreSQL `dipxinh`, thử happy path/invalid/403/409/expiry/money/tenant và đối chiếu DB. Ghi evidence BE+FE/Test ID trong Excel trước khi đánh `Verified`.
4. **Regression:** nếu sửa shared contract, cập nhật OpenAPI/client và rerun các slice đã xong; giữ WIP 1 backend + 1 frontend task (hoặc tối đa 2 task).
5. **Gate:** G2 = **Backend API Ready/Freeze** trước release, G3 = **Integrated FE UAT Ready**, G4 Production Ready, G5 Pilot Accepted; G2 **không khóa thời điểm FE bắt đầu**.

### 3.2. Chuỗi feature slices và task tương ứng

| Slice | Backend deliverable trọng tâm | Frontend có thể triển khai ngay | Bằng chứng đóng slice |
|---|---|---|---|
| VS00 — Nền tảng | `B01-01..16` (vẫn cần clean-DB migration test) | `F01-01..04,09..12` sau scaffold; shell/theme/mock API | FE dev server + BE health/API reachable + CI; không gọi là G2 |
| VS01 — Identity | `B02-01..16` | `F01-05..08`; `F03-13` | Login/refresh/logout browser thật + CSRF/Origin/session tests |
| VS02 — Shop/RBAC | `B03-01..12` | `F02-01..03`, `F03-01`, `F04-01/03` | Đổi shop, owner roles, cross-tenant 403/404 |
| VS03 — Plan/Quota | `B04-01..10` | `F02-17`, `F04-04..06` | Grace 3d/expired + safe old-order operations |
| VS04 — Catalog/Media | `B05-01..12` | `F02-04..05`, `F03-02..03` | Product/variant CRUD và listing storefront thật, media public/private |
| VS05 — QR & Stock | `B06-01..12` | `F02-06`, availability parts `F02-07` | QR scan, stock movement, per-shop invariants |
| VS06 — Pricing/Quotes | `B07-01..10` | `F03-04`, pricing preview `F03-05` | Gói tối ưu, seasonal, 30% advance/variant deposit snapshots |
| VS07 — Rental Booking | `B08-01..21` | `F02-08..09`, `F03-05..06` | End-to-end hold 15+15, duplicate QR concurrency, late payment |
| VS08 — Operations | `B09-01..18` | `F02-10..13`, `F03-11` | Handover, return QC, fitting, failed delivery, conflict |
| VS09 — Finance | `B10-01..18` | `F02-14..15`, finance/customer status in F03 | Payment verified, ledger/refund/incident approvals + idempotency |
| VS10 — Sales | `B11-01..18` | `F02-16`, `F03-07..10` | Cart 30m → checkout → verified → fulfillment → partial return |
| VS11 — Notification/Platform | `B12-01..15` | `F03-12`, `F02-17`, `F04-02/07` | Outbox retry, waitlist notify-only, tenant-scoped reports |
| VS12 — Hardening/UAT | `B13-01..15`, tests liên phase | `F02-18`, `F03-14..15`, `F04-08`, `F05-01..10` | G2/G3 sign-off, cross-browser E2E, no critical open defect |
| VS13 — Release/Pilot | `R01`, `R02` | Production build/cert/prerender & shop onboarding | G4/G5 sign-off, backup restore dry-run, reconciled money |

**Quan hệ phụ thuộc theo task:** Excel `Tasks!H` và phụ lục “Delivery Slices” xác định **điểm BE API tối thiểu**, không phải tất cả APIs của phase đã xong. Ví dụ `F03-02` bắt đầu sau `B05-07`, không phụ thuộc `F02-18`; `F02-10` sau `B09-04`, không đợi B13. **Task FE vẫn cần F01 foundation thực tế**, dù cột dependency ghi 1 mốc BE gần nhất (kiểm trong slice checklist).

### 3.3. Tiến độ thực tế và bảo toàn database

- B01-01..04 được báo `Done` ở tracker nhưng **thiếu evidence/commit link**, vì vậy `Verified=0` là hợp lý. B01-05 `In Progress`: **Flyway V1–V9 đã được báo áp dụng và kiểm thử constraint thủ công**, còn thiếu **clean DB apply/validate tự động**, Maven verify, CI/commit để coi là Done.
- V1 extension; V2 identity; V3 tenant; V4 catalog; V5 rental booking; V6 rental operations; V7 finance/deposit; V8 SaaS; V9 notifications/outbox. **Đây là schema DB, chưa phải API/logic đã hoạt động.**
- Tiếp tục dùng database local `dipxinh` hiện tại. Dùng **PostgreSQL Testcontainers tạo/xóa môi trường test tạm** trong `B01-11` và CI để kiểm sạch từ đầu; không bắt người dùng duy trì database `dipxinh_flyway_verify` riêng.
- **Không sửa Flyway V1–V9 đã applied**; thêm `V10+` hoặc phiên bản kế tiếp phù hợp nếu cần bổ sung bảng/constraints. ERD phải phân biệt “đã có ở migration”, “thiết kế đề xuất chưa migrate”, và “tính năng chưa code”.

**Quy ước quản lý:** Handbook Markdown vẫn không chứa checkbox/task status từng dòng; Excel là nguồn duy nhất cho Status/Actual/Test/Evidence và Verified. Các Task ID 293 giữ nguyên. Các `B00` business decisions nằm ngoài backlog code. Việc FE chuyển sớm không giảm các test/gate cuối pilot.


## 4. Mục lục phase

- [B01 — Repository, Spring Boot, PostgreSQL và CI](#b01)
- [B02 — Authentication, session và token rotation](#b02)
- [B03 — Shop, tenancy, roles và permissions](#b03)
- [B04 — Subscription Trial và entitlement](#b04)
- [B05 — Catalog, variants, bundles và media](#b05)
- [B06 — Inventory QR và stock bán](#b06)
- [B07 — Pricing, quotes và policy snapshots](#b07)
- [B08 — Rental Booking, hold và phân bổ QR](#b08)
- [B09 — Rental Operations, fitting và fulfilment](#b09)
- [B10 — Finance, payment verification và ký quỹ](#b10)
- [B11 — Sales cart, online checkout và SaleOrder (mở rộng mới)](#b11)
- [B12 — Waitlist, notification, reporting và back-office APIs](#b12)
- [B13 — Backend hardening & API freeze gate](#b13)
- [F01 — Frontend foundation, design system và Auth UI](#f01)
- [F02 — Shop Dashboard (Owner, Manager, Staff)](#f02)
- [F03 — Customer Storefront và checkout](#f03)
- [F04 — Platform Admin console](#f04)
- [F05 — Integration, accessibility và UAT rehearsal](#f05)
- [R01 — Production infrastructure, security và deployment](#r01)
- [R02 — Pilot 1–2 shop, feedback và launch acceptance](#r02)
- [A01 — AI Try-On beta (sau pilot)](#a01)
- [A02 — AI Smart Outfit Discovery (P2 optional, sau pilot)](#a02)

## 5. Implementation Specifications — 303 task (293 baseline + 10 A02 optional P2)

<a id="b01"></a>
## B01 — Repository, Spring Boot, PostgreSQL và CI

**Stage:** BACKEND · **Mục tiêu:** Các thư mục, bộ khung và môi trường build đủ để backend chạy repeatably · **Phase trước:** Pre-development design baseline.

### A. Luồng nghiệp vụ / phạm vi

Một repository duy nhất nhưng BE tách theo domain. PostgreSQL là nguồn dữ liệu giao dịch; các giới hạn quyền, khóa, money và idempotency cần được dự trù từ migration đầu tiên.

Schema trong file starter chỉ để tham khảo: khi chuyển thành Flyway cần kiểm lại composite FK, constraints, indexes, khả năng nâng cấp và các module mới như Sale checkout.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** central error codes/problem details; Clock, Money, CorrelationId; infrastructure/test fixtures.
- **Bất biến bắt buộc:** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.
- **Điều kiện kết thúc phase:** Một lệnh khởi chạy local, pipeline compile+unit, migrations versioned, healthcheck xanh

### Phối hợp BE ↔ FE theo vertical slice

Cặp FE bắt đầu sau scaffold: `F01-01/02/03/09/10/11/12`. B01-05 clean DB test có thể chuyển sang B01-11 Testcontainers; không thao tác DB verify cố định.

### C. Hướng dẫn từng task

### `B01-01` — Tạo mono-repo và quy ước nhánh

**Ưu tiên:** P0 · **Ước lượng gốc:** 2h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Repository phải lưu được BE, FE, infra và tài liệu, nhưng có thể chạy BE độc lập cho giai đoạn đầu.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/`, `frontend/`, `infra/`, `docs/`, `.github/workflows/` | Thư mục gốc đúng trách nhiệm: Java backend, React frontend, deploy infra, tài liệu và CI. |
| `.gitignore`, `.editorconfig` | Bỏ qua `.env`, build artifacts, IDE, binary secrets; thống nhất UTF-8, newline, indent. |
| `README.md` | Tổng quan DịpXinh, yêu cầu cài đặt, lệnh chạy local, cấu trúc repo và cách chạy tests. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Thư mục backend frontend infra docs, .gitignore, README và commit naming.
2. Tạo cấu trúc /backend /frontend /infra /docs, gitignore, README khởi chạy, convention commit/branch, template PR với test evidence.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Clone trên máy mới không cần đường dẫn cá nhân, không bị commit .env/secret/IDE cache.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Clone trên máy mới không cần đường dẫn cá nhân, không bị commit .env/secret/IDE cache

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** clone mới follow README khởi chạy được.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-02` — Khóa Java 21, Maven wrapper và Spring Boot

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Phiên bản JDK và framework khác nhau có thể làm lỗi tương thích các starter/test package.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/pom.xml`, `mvnw`, `.mvn/wrapper/*` | Khóa Java 21; Spring Boot và starter có compatibility đã kiểm tra; các dependency tối thiểu. |
| `backend/src/main/java/com/dipxinh/DipXinhApplication.java` | Entry-point; `mvnw spring-boot:run` start được và `mvnw verify` hoạt động. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Spring Initializr, kiểm tra compatibility thực tế; plugin checkstyle/formatter.
2. Chốt Java 21, Maven Wrapper, stable Spring Boot version đã kiểm chứng, starter web/security/data-jpa/validation/actuator/test; pin plugin versions.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Clean checkout chạy ./mvnw verify; không yêu cầu Maven/JDK ngầm ngoài tài liệu chuẩn bị.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Clean checkout chạy ./mvnw verify; không yêu cầu Maven/JDK ngầm ngoài tài liệu chuẩn bị

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** ./mvnw clean verify thành công.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-03` — Tạo modular monolith packages

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Modular Monolith cho phép một deployment nhưng vẫn chia domain: module Finance không tùy tiện thao tác Entity của Booking.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/<module>/` | Package theo module; root chứa facade/contract nếu cần, nội bộ trong `internal/`. |
| `*/internal/{web,application,domain,infrastructure}/` | Phân tầng theo chức năng; module khác không truy cập trực tiếp private repository/entity. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** com.dipxinh.identity,saas,catalog,inventory,booking,operations,pricing,finance,notification,sales,shared.
2. Tạo package identity/saas/catalog/inventory/pricing/booking/operations/finance/sales/notification/shared theo api/application/domain/infrastructure; interface module công khai.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- ArchUnit/Modulith không cho controller gọi repository module khác; shared không phình thành module nghiệp vụ chung.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** ArchUnit/Modulith không cho controller gọi repository module khác; shared không phình thành module nghiệp vụ chung

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Build chạy, package boundaries mô tả.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-04` — Cài PostgreSQL dev bằng Compose

**Ưu tiên:** P0 · **Ước lượng gốc:** 2h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

PostgreSQL có extension btree_gist và range constraints bắt buộc cho chống đặt thuê trùng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/docker/compose.dev.yml` | PostgreSQL service/volume/healthcheck/internal network; DB chỉ expose local dev. |
| `.env.example` | Ví dụ biến môi trường không có passwords thật, DB credentials demo riêng cho local. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** postgres volume, healthcheck, port/env không commit secret.
2. Cấu hình docker-compose postgres, volume, healthcheck, user DB ít quyền, local port, env.example; tạo hướng dẫn reset test data an toàn.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Container restart không mất volume; ứng dụng connect được; không cấu hình mật khẩu thật vào Git.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Container restart không mất volume; ứng dụng connect được; không cấu hình mật khẩu thật vào Git

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Compose up → pg_isready và app connect được.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-05` — Đưa starter SQL thành Flyway migrations nhỏ

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Starter SQL là bản tham chiếu, không được copy làm migration production mà không xét dependency và evolution.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__*.sql` | Migrations theo thứ tự FK, index/extension, mới tạo bảng. Không copy nguyên starter SQL mà chưa review. |
| `backend/pom.xml` | Flyway enabled; startup schema clean và migration phiên bản cũ đều kiểm thử được. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Kiểm tra DDL trước khi dùng, tách theo domain và thứ tự dependency.
2. Tách migration V001… theo identity, tenant, catalog, booking, ops, finance, SaaS; rà index, FK và extension, seed data có thứ tự; tránh sửa version đã áp dụng.
3. Viết migration/kiểm chứng cấu trúc hoặc architecture test đúng phạm vi task; chạy với DB/CI sạch và xác minh việc nâng cấp không phá quan hệ dữ liệu hiện có.
4. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Database trống chạy lên cùng schema; Flyway validate qua lại nhiều lần, lỗi migration dừng deploy.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Database trống chạy lên cùng schema; Flyway validate qua lại nhiều lần, lỗi migration dừng deploy

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Flyway clean DB apply từ đầu, không có chỉnh sửa V cũ.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-06` — Rà soát constraint và composite FK tenant

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** TEN-02;T01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop-scoped FK phải không thể tham chiếu booking, product hay payment thuộc shop khác.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/shared/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Đối chiếu DB starter với docs, index and GiST extension.
2. Đánh dấu mọi table tenant-scoped, UUID/composite UNIQUE(shop_id,id), composite FK, indexes và policy xóa; bổ sung checklist query scope trong repositories.
3. Viết migration/kiểm chứng cấu trúc hoặc architecture test đúng phạm vi task; chạy với DB/CI sạch và xác minh việc nâng cấp không phá quan hệ dữ liệu hiện có.
4. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- SQL cố gán order shop A đến product shop B thất bại; không nhầm DB constraint với authorization.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** SQL cố gán order shop A đến product shop B thất bại; không nhầm DB constraint với authorization
- **Đối chiếu regression:** TEN-02, T01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Có checklist thiếu/đủ và integration test mẫu.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-07` — Cấu hình local/test/prod profiles

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Các environment khác nhau về email, secrets, DB và logging nhưng chung codebase.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B01-07.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** .env.example, secret placeholders, CORS/cookie settings dự kiến same-origin.
2. Viết profile local/test/prod, cấu hình validate required secrets, externalized URLs, timezone, datasource pool; fake adapters cho test.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Prod không khởi động nếu thiếu secret bắt buộc, profile test không gửi email thật hoặc sửa DB production.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Prod không khởi động nếu thiếu secret bắt buộc, profile test không gửi email thật hoặc sửa DB production

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** secrets không lộ repository; app profile dev/test chạy.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-08` — Tạo shared error handler

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

FE cần nhận lỗi ổn định thay vì stack trace, nhất là conflict 409 và lỗi tiền không hợp lệ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `shared/web/GlobalExceptionHandler.java` | Mapping Bean Validation, domain failures, unexpected errors thành Problem Details. |
| `shared/error/{ErrorCode,DomainException}.java` | Mã lỗi ổn định, correlation ID, không lộ stacktrace/token; controller trả đúng HTTP. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Problem Details, mã lỗi business, validation map, correlation id.
2. Tạo GlobalExceptionHandler, RFC problem response, validation details, business code, correlation-id; map NotFound/Forbidden/Conflict.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Lỗi giữ QR trùng trả 409 kèm code; 500 không lộ SQL/JWT/stack trace.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Lỗi giữ QR trùng trả 409 kèm code; 500 không lộ SQL/JWT/stack trace

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 400/401/403/404/409 error format nhất quán.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-09` — Định nghĩa clock, money, timezone

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ngày nhận/trả và thời điểm hoàn tiền là thời gian thực; giá tiền không dùng double/float.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/pom.xml` / `backend/src/main/...` / `infra/` | Cấu hình hoặc lớp hạ tầng tương ứng với tên task; tham số rõ ràng, không chứa secret. |
| `backend/src/test/java/com/dipxinh/shared/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Inject Clock, Money BigDecimal NUMERIC, UTC Instant, local shop timezone.
2. Dùng Clock được inject, Instant/OffsetDateTime UTC ở DB, timezone shop khi hiển thị; BigDecimal scale/currency rule, round mode; test DST/time boundaries.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Khoảng [start,end) cho phép hai lịch sát nhau; tính tiền VND không sai do floating point.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Khoảng [start,end) cho phép hai lịch sát nhau; tính tiền VND không sai do floating point

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Test timezone and rounding không phụ thuộc máy.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-10` — Thêm Spring Security khung ban đầu

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Bảo mật nền phải chạy trước khi làm auth nghiệp vụ để không vô tình mở API admin.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/pom.xml` / `backend/src/main/...` / `infra/` | Cấu hình hoặc lớp hạ tầng tương ứng với tên task; tham số rõ ràng, không chứa secret. |
| `backend/src/test/java/com/dipxinh/shared/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Default deny, public routes whitelist, security headers và basic password encoding.
2. Cấu hình SecurityFilterChain stateless JWT placeholder, CORS allowlist và CSRF strategy cookie endpoint, public allowlist, default deny.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Endpoint business không có token trả 401; không thể mở toàn bộ /v1/** vô điều kiện.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Endpoint business không có token trả 401; không thể mở toàn bộ /v1/** vô điều kiện

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Endpoint nội bộ không public do sai cấu hình.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-11` — Tạo Testcontainers PostgreSQL

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Concurrency tests cần đúng engine PostgreSQL để kiểm tra GiST, row lock, isolation.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/shared/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Integration profile chạy DB thực + Flyway từng test suite.
2. Khởi tạo Testcontainers PostgreSQL, Flyway schema test, data fixture per-test, lifecycle CI; tách transactional assertions sau concurrent calls.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Test tạo hai transaction thực cùng giành hàng có DB conflict đúng; local và CI tái hiện được.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Test tạo hai transaction thực cùng giành hàng có DB conflict đúng; local và CI tái hiện được

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Một integration test thật thành công CI.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-12` — Tạo architecture tests

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tách module không tự bảo vệ nếu lập trình viên import nhầm repository/entity từ module khác.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B01-12.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** ArchUnit hoặc Modulith verifier bắt cycle và cross-module private repository.
2. Viết architecture tests cấm cross-module infrastructure/private domain, controller→repository, cyclic dependencies; document allowed interfaces/events.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Cố tình thêm dependency sai khiến test fail với thông báo cụ thể.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Cố tình thêm dependency sai khiến test fail với thông báo cụ thể

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Test fail khi cố vi phạm module boundary.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-13` — Thiết lập OpenAPI và REST API collection

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Trong giai đoạn BE-first, OpenAPI/Bruno/Postman chính là giao diện kiểm thử chính.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/shared/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Swagger docs, cấu trúc collection lưu repo, sample vars local.
2. Cấu hình swagger schemas/auth/error, tạo collection theo module và environment, test login token/cookie/tenant header hợp lệ.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Người khác nhập collection và gọi flow mẫu bằng API không cần FE.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Người khác nhập collection và gọi flow mẫu bằng API không cần FE

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Generate /v3/api-docs và gọi smoke request.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-14` — Thiết lập GitHub Actions backend CI

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

CI giúp phát hiện regression trước khi code backend ngày càng lớn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B01-14.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Maven verify + unit + integration (Testcontainers), cache build.
2. Workflow checkout JDK21 cache Maven, style/compile/unit/integration security; PR status bắt buộc; không sử dụng prod secrets.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Pull request có failing test bị đánh dấu failed; clean clone build trong CI xanh.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Pull request có failing test bị đánh dấu failed; clean clone build trong CI xanh

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Push PR báo xanh/đỏ rõ.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-15` — Logging, Actuator, request ID

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi xảy ra double-charge hoặc sai đơn, cần tìm được request mà không đưa PII ra logs.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/pom.xml` / `backend/src/main/...` / `infra/` | Cấu hình hoặc lớp hạ tầng tương ứng với tên task; tham số rõ ràng, không chứa secret. |
| `backend/src/test/java/com/dipxinh/shared/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Health/readiness, log không có token hoặc thông tin nhạy cảm.
2. JSON log correlation-id, shop-id pseudonym, no access/refresh token, Actuator health/readiness, error metrics.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Tra cùng một transaction qua logs mà không hiện mật khẩu, cookie, thông tin khách thô.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Tra cùng một transaction qua logs mà không hiện mật khẩu, cookie, thông tin khách thô

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Health ok, logs masked, request ID qua request.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B01-16` — Seed demo shop A/B và test fixtures

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** Design baseline đã review (ngoài Excel backlog) · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Cần dữ liệu của ít nhất hai shop để test tenant isolation; chỉ một shop không chứng minh được phân quyền.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B01-16.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** repository/cấu hình/toolchain của task, phiên bản và biến môi trường cần có; không đòi dữ liệu nghiệp vụ đã tạo.
- **Output:** file cấu hình/code nền tảng, lệnh chạy và kết quả xác minh trên máy sạch có thể lặp lại.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Seed idempotent dành riêng dev/test, không seed mật khẩu prod.
2. Seed shop A/B, owner/staff/customer, variants và QR, stock bán, chính sách, test fixtures reset sạch.
3. **Quy tắc phase (khi liên quan):** Không commit secret. `ddl-auto=validate`; Flyway là chủ migrations; dùng PostgreSQL thật cho tests cạnh tranh.

**5) Edge cases / xử lý lỗi**

- Một bộ fixtures tạo kịch bản A/B độc lập và không lộ data shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** máy dev mới và repo sạch; **When** chạy bước cài/build; **Then** các lệnh chuẩn thành công và không cần thao tác ngoài hướng dẫn.
- **Given** thiếu env/DB/constraint hoặc chạy setup lần hai; **When** thực thi; **Then** lỗi rõ ràng hoặc an toàn/idempotent.
- **Case bắt buộc riêng của task:** Một bộ fixtures tạo kịch bản A/B độc lập và không lộ data shop khác

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** DB test có 2 tenant; reset chạy lại không nhân đôi.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.1–7.2, §9.2; Schema starter; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b02"></a>
## B02 — Authentication, session và token rotation

**Stage:** BACKEND · **Mục tiêu:** User/Session/Refresh; một request không dùng quyền shop lưu trong token thay việc xác minh membership · **Phase trước:** B01.

### A. Luồng nghiệp vụ / phạm vi

Một khách hàng có thể đăng nhập vào nhiều storefront; một nhân viên có thể có membership ở nhiều shop. Login xác định **user+session**, quyền thao tác được kiểm tra lại tại từng shop.

Access JWT ngắn hạn; refresh opaque chỉ lưu hash ở DB, gửi bằng HttpOnly cookie và **rotate mỗi refresh**. Token đã dùng bị replay thì revoke session; FE sau này phải single-flight để không tự tạo replay.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** app_users(id,email,password_hash,status); auth_sessions(id,user_id,absolute_expires_at,revoked_at); auth_refresh_tokens(token_hash,session_id,parent_token_id,used_at); shops(id,slug,status); shop_memberships(shop_id,user_id,role_id); permissions.
- **Bất biến bắt buộc:** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
- **Điều kiện kết thúc phase:** T17–T24 pass; access JWT + refresh opaque hash, logout revoke hoạt động

### Phối hợp BE ↔ FE theo vertical slice

Khi `B02-03/04/06` có contract, làm `F01-05/06/07`, khi `/v1/me` sẵn sàng kết nối `F03-13`; đừng đợi B02-16 để bắt đầu UI. Token refresh cookie + CSRF phải test browser thật.

### C. Hướng dẫn từng task

### `B02-01` — AppUser và credential lifecycle

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

User toàn cục có thể là thành viên nhiều shop, tài khoản có trạng thái, mật khẩu không lưu plaintext.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `identity/internal/{web,application,domain,infrastructure}/` | Endpoint/use case/session-token records, validation và authorization của auth flow. |
| `backend/src/test/java/com/dipxinh/identity/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Entity+JPA email normalized, password encoder, status ACTIVE/DISABLED.
2. Xây AppUser, normalized unique email, password hash encoder, lock/deactivate lifecycle, auditing; tránh lưu secret trong DTO/log.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đăng nhập sai và user disabled đều không tiết lộ hash; user có thể join 2 shop qua memberships.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đăng nhập sai và user disabled đều không tiết lộ hash; user có thể join 2 shop qua memberships

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không lưu plain password, uniqueness enforced.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-02` — Register và verify email policy

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đăng ký owner/customer có thể yêu cầu verify email; policy cần chốt trong B00 nếu chưa có.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Chốt login/onboarding pilot, verification/reset theo kênh email và token expiry.
2. Thiết kế register và email verification token một lần, TTL, resend throttling, xử lý duplicate email thống nhất.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Link verify quá hạn/dùng lại không kích hoạt; API chống đoán email đã tồn tại.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Link verify quá hạn/dùng lại không kích hoạt; API chống đoán email đã tồn tại

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không có self-register tenant admin ngoài policy.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-03` — POST /v1/auth/login

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T17

**1) Bối cảnh và mục tiêu nghiệp vụ**

Login tạo phiên theo thiết bị; chỉ nhập đúng mật khẩu chưa có nghĩa membership shop hợp lệ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `identity/internal/web/AuthController.java` | `POST /v1/auth/login` nhận email/password và trả access token, đặt refresh cookie HttpOnly. |
| `identity/internal/application/LoginUseCase.java` | Validate user ACTIVE, so khớp password hash, tạo session + refresh hash trong transaction. |
| `identity/internal/web/request/LoginRequest.java` | Email chuẩn hóa, password input; response không chứa password_hash hoặc refresh raw. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Verify credentials + account active, create auth_session/device.
2. Validate credentials/status, tạo auth_session và refresh_token trong transaction, set-cookie, trả JSON access token.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Wrong password bị reject; session/token không được sinh nếu login thất bại.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Wrong password bị reject; session/token không được sinh nếu login thất bại
- **Đối chiếu regression:** T17 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 200 JWT JSON; cookie HttpOnly; 401 generic on invalid.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-04` — Cấp JWT access token

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T17

**1) Bối cảnh và mục tiêu nghiệp vụ**

JWT access chỉ sống ngắn, mang danh tính phiên chứ không nên là nguồn quyền shop bất biến.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `identity/internal/{web,application,domain,infrastructure}/` | Endpoint/use case/session-token records, validation và authorization của auth flow. |
| `backend/src/test/java/com/dipxinh/identity/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** claims sub/sid/iss/aud/iat/exp/jti, signing key config, ttl ngắn.
2. Ký JWT với sub/sid/iss/aud/iat/exp/jti, key từ secret config, validate signature/issuer/audience/clock skew.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- JWT sửa payload hoặc hết hạn không được chấp nhận; sid gắn đúng auth_sessions.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** JWT sửa payload hoặc hết hạn không được chấp nhận; sid gắn đúng auth_sessions
- **Đối chiếu regression:** T17 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Token signature/audience/expiry kiểm thử tự động.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-05` — Sinh opaque refresh + hash DB

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T17

**1) Bối cảnh và mục tiêu nghiệp vụ**

Refresh là chuỗi ngẫu nhiên opaque có thể thu hồi, không phải JWT thứ hai.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** CSPRNG 256-bit+, SHA256 hash, token chain parent_token_id.
2. Sinh CSPRNG >=256 bit, hash SHA-256 lưu DB, cookie HttpOnly Secure SameSite=Lax host-only Path=/v1/auth; không trả token gốc ở body.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không truy xuất raw refresh token từ DB/log/JSON; cookie settings đúng khi chạy HTTPS.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không truy xuất raw refresh token từ DB/log/JSON; cookie settings đúng khi chạy HTTPS
- **Đối chiếu regression:** T17 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** DB không có raw token, cookie đúng flags.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-06` — POST /v1/auth/refresh rotation

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T17;T19

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mỗi lần refresh đổi refresh secret và đánh dấu token cũ đã USED, không tái sử dụng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `identity/internal/application/RotateRefreshTokenUseCase.java` | Khóa session/token trong transaction; USED old token, sinh một token successor, commit. |
| `identity/internal/web/AuthController.java` | POST refresh qua cookie, Origin/CSRF hợp lệ; rotate cookie mới và trả JWT mới. |
| `identity/internal/infrastructure/AuthRefreshTokenRepository.java` | Truy vấn hash token và row locking; DB chỉ giữ hash. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Lock session/token FOR UPDATE, old used/new create trong 1 transaction.
2. Lock auth_session/token FOR UPDATE, kiểm tra expiry/status, mark used, insert successor, commit rồi issue JWT/cookie.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Refresh thành công dùng token mới; token đã dùng không thể refresh lần hai.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Refresh thành công dùng token mới; token đã dùng không thể refresh lần hai
- **Đối chiếu regression:** T17, T19 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Refresh trả token mới, old USED.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-07` — Detect refresh replay và revoke family

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T18

**1) Bối cảnh và mục tiêu nghiệp vụ**

Token cũ xuất hiện lại có thể là đánh cắp session; phải revoke cả family thay vì chỉ báo lỗi.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Khi token đã used gửi lại, thu hồi session + descendants theo chính sách.
2. Phát hiện used/revoked refresh hash, đánh reuse_detected_at, revoke session và successor, clear cookie, trả 401.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Khi replay refresh cũ, access JWT trước đó cũng không dùng được nhờ sid check.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Khi replay refresh cũ, access JWT trước đó cũng không dùng được nhờ sid check
- **Đối chiếu regression:** T18 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Reuse trả 401; không để token khác active.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-08` — Concurrent refresh integration test

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T19

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hai tab SPA có thể gửi refresh đồng thời làm hệ thống tự xem request sau là tấn công.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/identity/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B02-08.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** 2 request cùng token, race and client single-flight contract.
2. Viết integration test 2+ request cùng một cookie, transaction lock; định nghĩa kết quả một successor và cơ chế client single-flight sau này.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không tồn tại hai active descendants; event replay có phản ứng xác định và không rò raw token.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không tồn tại hai active descendants; event replay có phản ứng xác định và không rò raw token
- **Đối chiếu regression:** T19 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Tối đa 1 successor active; có replay policy deterministic.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-09` — POST logout + logout-all

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T20

**1) Bối cảnh và mục tiêu nghiệp vụ**

Logout một thiết bị khác logout tất cả; cả hai phải ngừng cho phép sid đó truy cập ngay.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Revoke current/all auth_sessions, clear cookie.
2. Revoke current session idempotent, logout-all revoke session user, clear cookie, bảo vệ origin/CSRF.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Logout current không làm rớt thiết bị khác; logout-all từ chối JWT cũ ở tất cả thiết bị.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Logout current không làm rớt thiết bị khác; logout-all từ chối JWT cũ ở tất cả thiết bị
- **Đối chiếu regression:** T20 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Logout vô hiệu phiên đúng phạm vi.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-10` — List/revoke session thiết bị

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T20;T24

**1) Bối cảnh và mục tiêu nghiệp vụ**

Người dùng cần xem và đóng những phiên đăng nhập lạ mà không thấy token bí mật.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** GET sessions, DELETE sessions/{id} owner-only.
2. GET sessions metadata hạn chế, DELETE sessionId xác minh ownership, audit revoked_at/reason.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không thể xem hoặc revoke session người khác; không expose IP nguyên bản nếu không cần.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không thể xem hoặc revoke session người khác; không expose IP nguyên bản nếu không cần
- **Đối chiếu regression:** T20, T24 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không đọc/thu hồi device của user khác.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-11` — Authorize JWT sid per request

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T20;T21

**1) Bối cảnh và mục tiêu nghiệp vụ**

JWT có thể còn thời hạn sau logout, nên backend phải kiểm tra trạng thái session mỗi protected request.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Resource API check sid revoked, user status active, permissions dynamic.
2. Đọc sid, kiểm tra user active và auth_sessions không revoked/expired; cache chỉ dùng nếu invalidate đúng.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Sau logout, một JWT chưa hết exp vẫn nhận 401 khi gọi API.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Sau logout, một JWT chưa hết exp vẫn nhận 401 khi gọi API
- **Đối chiếu regression:** T20, T21 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** JWT cũ từ session logout không dùng tiếp.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-12` — Password change/reset & forced revocation

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T21

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đổi/reset mật khẩu cần ngắt phiên có khả năng bị lộ; email reset có one-time TTL.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Reset token one-use, password change revoke all sessions.
2. Cấp reset token dùng một lần, verify old password khi change, cập nhật hash, revoke sessions theo policy, audit.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Reset link dùng lại thất bại; phiên cũ không dùng lại được, password mới đăng nhập được.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Reset link dùng lại thất bại; phiên cũ không dùng lại được, password mới đăng nhập được
- **Đối chiếu regression:** T21 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Token/reset invalid reuse; account disabled blocked.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-13` — Origin/CSRF cho cookie refresh/logout

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T23

**1) Bối cảnh và mục tiêu nghiệp vụ**

Refresh/logout dùng cookie tự gửi của trình duyệt nên cần chống request cross-site giả mạo.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** CORS allowlist, Origin check, CSRF token strategy, SameSite Lax.
2. Kiểm Origin/Referer theo allowlist và CSRF token/strategy được chốt; giữ CORS credentials chính xác khi same-origin.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- POST forged cross-origin không rotate/revoke session; request hợp lệ cùng origin hoạt động.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** POST forged cross-origin không rotate/revoke session; request hợp lệ cùng origin hoạt động
- **Đối chiếu regression:** T23 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Request cross-origin forgery bị 403.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-14` — Login throttle và chống enumeration

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Brute force/login enumeration khiến shop owner bị tấn công hoặc lộ email tồn tại.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** App-level basic rate limiting / throttling, error generic; không bắt buộc Redis.
2. Rate limit theo IP/account có ngưỡng cấu hình, backoff, generic error, monitor failed attempts.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- 100 password sai bị throttle; response không xác nhận email tồn tại hay không.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** 100 password sai bị throttle; response không xác nhận email tồn tại hay không

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không đoán ra user có tồn tại qua error khác nhau.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-15` — User profile GET /v1/me

**Ưu tiên:** P0 · **Ước lượng gốc:** 2h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Sau login FE phải biết user đang thuộc shop nào và có permissions gì, không tin dữ liệu client tự truyền.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** User global, memberships được phép, không leak PII.
2. GET /v1/me trả profile tối thiểu, memberships active, shops/roles, không trả hash/token; lọc shop suspended.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- User bị rút membership sẽ không nhìn thấy shop đó sau refresh profile.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** User bị rút membership sẽ không nhìn thấy shop đó sau refresh profile

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Trả dữ liệu user hiện tại tối thiểu, 401 khi revoke.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B02-16` — Auth API contract và security regression

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B01-16` · **Test IDs:** T17-T24

**1) Bối cảnh và mục tiêu nghiệp vụ**

Auth ảnh hưởng mọi module; regression phải chạy trước khi xây features khác.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/identity/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B02-16.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** OpenAPI, security tests expired/disallowed roles.
2. OpenAPI login/refresh/logout/sessions/me, collection cookie + header, tests T17–T24 về replay/concurrency/expiry/revoke/CSRF.
3. **Quy tắc phase (khi liên quan):** Không bao giờ trả raw refresh token trong JSON/DB; rotate và revoke phải trong transaction; Origin/CSRF được test.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T17–T24 pass trên Postgres test; có ví dụ request và mã lỗi cho FE.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T17–T24 pass trên Postgres test; có ví dụ request và mã lỗi cho FE
- **Đối chiếu regression:** T17-T24 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T17–T24 suite và collection xanh.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §7.4; ERD Auth §1A; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b03"></a>
## B03 — Shop, tenancy, roles và permissions

**Stage:** BACKEND · **Mục tiêu:** Shop/ShopMembership/permissions; server không tin shopId từ client · **Phase trước:** B02.

### A. Luồng nghiệp vụ / phạm vi

Shop A và shop B dùng chung schema nhưng không được nhìn thấy hoặc sửa dữ liệu của nhau. `shop_id` từ client không thể tự chứng minh quyền; backend luôn tra membership và resource ownership.

Dữ liệu public storefront là thông tin đã publish, không bao gồm số điện thoại riêng của khách, giao dịch tiền, ảnh biên bản; admin nền tảng cũng không mặc định được thao tác thay shop.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** app_users(id,email,password_hash,status); auth_sessions(id,user_id,absolute_expires_at,revoked_at); auth_refresh_tokens(token_hash,session_id,parent_token_id,used_at); shops(id,slug,status); shop_memberships(shop_id,user_id,role_id); permissions.
- **Bất biến bắt buộc:** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
- **Điều kiện kết thúc phase:** Shop A không đọc/ghi Shop B, T04/T22 pass và RBAC matrix được test

### Phối hợp BE ↔ FE theo vertical slice

Theo API `B03-02/08/10/11`, làm `F02-01/02/03`, `F03-01`, `F04-01/03`. RBAC ẩn UI chỉ là UX; backend phải từ chối thiếu quyền.

### C. Hướng dẫn từng task

### `B03-01` — Shop model và unique slug

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mỗi shop có slug công khai duy nhất dùng `/shop/{slug}`; slug thay đổi ảnh hưởng link chia sẻ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `identity/internal/{web,application,domain,infrastructure}/` | Shop/membership/permission model, handler/guards và tenant query. |
| `backend/src/test/java/com/dipxinh/identity/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** shops, settings, trạng thái ACTIVE/SUSPENDED, normalized slug path.
2. Tạo shop lifecycle, unique normalized slug, owner, locale/phone/logo, trạng thái hoạt động; cân nhắc immutable slug/redirect ADR.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đăng ký trùng slug trả 409; tìm slug vô hiệu không hiển thị dữ liệu private.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đăng ký trùng slug trả 409; tìm slug vô hiệu không hiển thị dữ liệu private

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** duplicate slug lỗi 409, dữ liệu scoped shop.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-02` — Shop create onboarding API

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner đăng ký shop là lúc tạo tenant, gói Trial và membership đầu tiên cùng có hiệu lực.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Owner tạo shop và trial, tenant context + default settings.
2. Transaction tạo shops + owner role/membership + settings/trial; validate fields, rollback toàn phần khi lỗi.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không xuất hiện shop mồ côi nếu tạo subscription lỗi; owner có quyền quản lý sau onboarding.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không xuất hiện shop mồ côi nếu tạo subscription lỗi; owner có quyền quản lý sau onboarding

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Tạo shop lập owner membership và trial atomically.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-03` — Membership và roles

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một user có thể là Staff shop A và Owner shop B nhưng không mang quyền chéo.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/identity/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Global user multi-shop, ShopOwner/Manager/Staff role mapping.
2. Tạo shop_memberships và shop_roles với uniqueness, trạng thái invitation/active, role assignment theo shop.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- User chuyển shop context thì quyền tính theo đúng shop đang chọn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** User chuyển shop context thì quyền tính theo đúng shop đang chọn

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Một user tham gia nhiều shop không lẫn quyền.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-04` — RolePermissions và capability list

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

RBAC theo chức năng: manager có thể điều hành booking nhưng quyền refund, giá, staff là permission riêng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Seed permission matrix theo chức năng inventory booking refunds staff.
2. Định danh capability catalog, role_permissions, default roles Owner/Manager/Staff, enforce deny by default.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Gỡ REFUND_APPROVE khỏi role khiến endpoint tương ứng trả 403 ngay.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Gỡ REFUND_APPROVE khỏi role khiến endpoint tương ứng trả 403 ngay

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Role API trả quyền phù hợp, không tự tin UI hide.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-05` — Tenant context resolver

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** T04

**1) Bối cảnh và mục tiêu nghiệp vụ**

shop_id gửi từ URL/body không đủ bằng chứng user có quyền ở shop đó.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `identity/internal/application/TenantContextResolver.java` | Resolve shop từ route/resource + server-side membership; không mặc định tin shop_id body. |
| `identity/internal/application/ShopAuthorizationPolicy.java` | Denied hoặc che giấu tồn tại khi resource của shop khác; quyền cập nhật dynamic. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Route shopId/slug map → membership + ownership server-side.
2. TenantContext lấy từ route/slug và active membership/session; xác thực resource ownership khi load ID; platform scope riêng.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Sửa shopId trong URL/body không giúp đọc đơn của shop khác.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Sửa shopId trong URL/body không giúp đọc đơn của shop khác
- **Đối chiếu regression:** T04 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Sửa shopId payload không vượt qua tenant.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-06` — Resource ownership repository query

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** T04

**1) Bối cảnh và mục tiêu nghiệp vụ**

Các query findById trần có nguy cơ trả record shop khác dù route đã được bảo vệ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/identity/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Dùng shop_id và composite FK khi xử lý ID tất cả domain.
2. Chuẩn hóa findByShopIdAndId, filter pagination/search, join scope, composite FK; review repository methods nguy hiểm.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- ID order shop B trên API shop A trả 404/403 và không leak tổng số record.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** ID order shop B trên API shop A trả 404/403 và không leak tổng số record
- **Đối chiếu regression:** T04 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Lookup foreign ID = 403/404, không leak detail.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-07` — Security annotations / policy services

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** T22

**1) Bối cảnh và mục tiêu nghiệp vụ**

Phân quyền phải kiểm tra ở use case, không chỉ ẩn nút FE.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/identity/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Permission checks động ở application boundary.
2. Dùng @PreAuthorize hay policy service với shop, membership, capability, resource state; test cả chủ thể và hành động.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff cố POST refund hoặc edit plan trực tiếp vẫn bị 403.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff cố POST refund hoặc edit plan trực tiếp vẫn bị 403
- **Đối chiếu regression:** T22 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Revoke permission có hiệu lực tức thời.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-08` — Invitations staff

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mời nhân viên qua email phải gắn một shop, role và trạng thái trước khi active.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/identity/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Invite email/token expiry/accept qua bảng tách riêng `shop_invitations` (do V3 đặt `shop_memberships.user_id NOT NULL` — 8A), check staff quota qua entitlement (`T3A`).
2. Tạo bảng `shop_invitations` ở migration `V10+` với `token_hash`, TTL `expires_at`, email unique theo pending invite, accept flow login/register → insert `shop_memberships` ACTIVE, revoke/resent, kiểm quota staff ở transaction.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Link mời hết hạn hoặc của shop khác không thể tham gia sai shop.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Link mời hết hạn hoặc của shop khác không thể tham gia sai shop

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Chỉ authorized role invite, token one-use.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-09` — Quản lý quyền của ShopOwner

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner thêm/bớt role có thể thay đổi quyền của nhân viên lập tức.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** CRUD role/permissions tùy scope không cho tự nâng quyền.
2. Quản lý membership CRUD, cấp role, disable/remove, không cho xóa owner cuối cùng; audit actor/time.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Tự xóa owner cuối bị chặn; staff bị khóa mất quyền ngay request sau.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Tự xóa owner cuối bị chặn; staff bị khóa mất quyền ngay request sau

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Staff không grant refund permission.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-10` — Shop profile và policy endpoints

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop tự cấu hình thông tin hiển thị và các policy vận hành nhưng không được thay lịch cũ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/identity/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/identity/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/identity/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** GET/PATCH logo/contact/location/timezone/payment instructions.
2. API profile/settings với validation and permission, policy versioning/snapshot where needed, update audit.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Giá, buffer mới áp dụng giao dịch mới; dữ liệu đã chốt giữ nguyên snapshot.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Giá, buffer mới áp dụng giao dịch mới; dữ liệu đã chốt giữ nguyên snapshot

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Chỉ owner/manager được sửa; validation chuẩn.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-11` — Quyền SystemAdmin platform

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

SystemAdmin chỉ quản lý platform, subscription, shop status; không tự coi mình là shop owner.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `identity/internal/{web,application,domain,infrastructure}/` | Shop/membership/permission model, handler/guards và tenant query. |
| `backend/src/test/java/com/dipxinh/identity/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Separate platform scope, suspend shop, view metadata only.
2. Role riêng platform scope, create/suspend/plan/invoice permissions; explicit impersonation nếu có phải ngoài V1.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- SystemAdmin không đọc ảnh AI riêng hoặc tự hoàn ký quỹ shop bằng API platform.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** SystemAdmin không đọc ảnh AI riêng hoặc tự hoàn ký quỹ shop bằng API platform

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Admin không mặc định sửa rental/deposit shop.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B03-12` — Cross-tenant integration suite

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `identity` · **Phụ thuộc:** `B02-16` · **Test IDs:** T04;T22

**1) Bối cảnh và mục tiêu nghiệp vụ**

Cross-tenant leakage là rủi ro critical, phải test cả GET và mutation, tìm kiếm và object storage.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/identity/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B03-12.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Hai shop, cùng user multi-membership, guessed IDs, object storage boundary.
2. Tạo matrix owner/staff/customer 2 shop, ID tamper, nested FK, export pagination, s3 signed-url.
3. **Quy tắc phase (khi liên quan):** Không leak dữ liệu shop khác ngay cả khi đoán UUID; membership và functional permissions kiểm tra ở API application layer.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T04 và scenario chéo shop pass: không trả response body/metadata của tenant khác.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T04 và scenario chéo shop pass: không trả response body/metadata của tenant khác
- **Đối chiếu regression:** T04, T22 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T04/T22 pass toàn API đại diện.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F1/F2, TEN-01/02, §3; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b04"></a>
## B04 — Subscription Trial và entitlement

**Stage:** BACKEND · **Mục tiêu:** Plan/ShopSubscription/Invoice/entitlement; hết hạn không được khóa trả đồ/hoàn tiền · **Phase trước:** B03.

### A. Luồng nghiệp vụ / phạm vi

Trial/Starter/Growth quyết định quyền tạo tài nguyên mới, quota staff/QR. Khi hết hạn gói, shop vẫn phải được phép trả đồ, giải quyết tiền và hoàn ký quỹ đang có.

Giá và quota cụ thể là tham số cần xác nhận khi pilot, không hardcode. Thu phí nền tảng khác hoàn toàn các khoản khách trả cho cửa hàng.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** saas_plans; shop_subscriptions(shop_id,plan_id,status,start/end); saas_invoices; entitlement limit counters.
- **Bất biến bắt buộc:** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
- **Điều kiện kết thúc phase:** Trial/Starter/Growth entitlement hoạt động, expired vẫn return/refund T14

### Phối hợp BE ↔ FE theo vertical slice

Theo `B04-08`, làm `F02-17` và `F04-04..06`; trial ended / 3-day grace / quota vượt hạn mức phải test qua FE.

### C. Hướng dẫn từng task

### `B04-01` — Seed SaaS plans cấu hình

**Ưu tiên:** P1 · **Ước lượng gốc:** 3h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Gói Trial/Starter/Growth đặt quota staff, QR và quyền tính năng; mức cụ thể chưa phải quyết định chính thức.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/saas/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Trial/Starter/Growth features, limits staff/rental units, price giả định.
2. Làm saas_plans data-driven, price/quota/feature flags/activation, seed dev, không hardcode number.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đổi giá gói mới không tự làm sai invoice/subscription snapshot cũ.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đổi giá gói mới không tự làm sai invoice/subscription snapshot cũ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Plan records có version, không hardcode.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-02` — Shop subscription lifecycle

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop bắt đầu trial, hết hạn, gia hạn hoặc bị suspend nhưng dữ liệu booking cũ còn quyền xử lý.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__saas_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/saas/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** TRIAL,ACTIVE,GRACE,EXPIRED/SUSPENDED; starts/ends.
2. Tạo subscription state, dates, plan link, history và entitlements; chốt grace/config.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Expired cấm tạo booking mới nhưng vẫn cho trả đồ, hoàn tiền, truy xuất đơn cũ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Expired cấm tạo booking mới nhưng vẫn cho trả đồ, hoàn tiền, truy xuất đơn cũ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Chuyển state hợp lệ và audit.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-03` — Entitlement checker service

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mỗi use case cần hỏi entitlement trước khi tạo tài nguyên, không tự tin FE đã khóa nút.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/saas/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Module public interface các capability theo shop/time.
2. Định nghĩa interface canCreateBooking/canAddStaff/canAddUnit, trả error code rõ theo shop scope.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Chặn booking mới trên API trực tiếp khi shop expired; không chặn hoàn ký quỹ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Chặn booking mới trên API trực tiếp khi shop expired; không chặn hoàn ký quỹ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Domain mới dùng guard dùng chung.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-04` — Enforce staff and unit quotas

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** SUB-02

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tăng hai staff/QR cùng lúc có thể vượt quota dù mỗi request nhìn thấy còn slot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/saas/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Transaction lock/quota checks on add new member/unit.
2. Lock quota target/transaction and COUNT scoped, kiểm trạng thái active, lệnh vượt quota 409.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hai request cuối chỉ một thành công; downgrade không xóa hàng đã nhập.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai request cuối chỉ một thành công; downgrade không xóa hàng đã nhập
- **Đối chiếu regression:** SUB-02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Concurrent create không vượt quota.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-05` — Subscription expiry restrictions

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** T14

**1) Bối cảnh và mục tiêu nghiệp vụ**

Subscription expired không được làm shop mất khả năng tất toán nghĩa vụ tài chính với khách.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/saas/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Chặn booking mới và sale tùy chính sách; cho operations/refunds tiếp.
2. Whitelist operations fulfil/return/refund/reconcile, chặn create new booking/unit/staff tùy entitlement; test.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T14: shop expired trả 403/409 khi new booking, nhưng hoàn ký quỹ và trả đồ vẫn xong.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T14: shop expired trả 403/409 khi new booking, nhưng hoàn ký quỹ và trả đồ vẫn xong
- **Đối chiếu regression:** T14 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T14 pass; existing order settlement allowed.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-06` — Manual SaaS invoice

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tiền SaaS shop trả cho nền tảng không được nhầm với khoản khách trả shop khi thuê/mua.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/saas/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Generate invoice/obligation for plan, payment pending.
2. Tạo saas_invoice, kỳ hạn/snapshot plan, manual verification, invoice statuses; audit admin.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Verify invoice không tạo rental PaymentTransaction và không tự tăng doanh thu shop.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Verify invoice không tạo rental PaymentTransaction và không tự tăng doanh thu shop

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Chỉ SystemAdmin verified SaaS payment.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-07` — Upgrade/downgrade

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Upgrade/downgrade thay quota nhưng không được phá dữ liệu hoặc đơn đang vận hành.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/saas/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Plan change, effective date, quota overuse grace policy.
2. Thiết kế request change, effectiveAt, quota enforcement sau downgrade, hạn chế tính năng mới, giữ dữ liệu lịch sử.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Từ Growth về Starter vẫn xem/hoàn trả QR vượt mức cũ nhưng không tạo thêm cho tới khi hợp lệ.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Từ Growth về Starter vẫn xem/hoàn trả QR vượt mức cũ nhưng không tạo thêm cho tới khi hợp lệ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Downgrade không xóa data.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-08` — Plan API + admin verification

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

SystemAdmin xác minh phí SaaS; shop Owner chỉ yêu cầu và xem gói của mình.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/saas/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** GET plans, POST change, invoice verify + role checks.
2. Viết plan list, subscription request/status, admin verify endpoint với permissions/audit, idempotency.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff không đổi plan; verify lặp không gia hạn hai lần.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff không đổi plan; verify lặp không gia hạn hai lần

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** OpenAPI and integration tests pass.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-09` — Subscription scheduler + audit

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hết hạn trial là biến cố thời gian, không phụ thuộc có ai đăng nhập mới kiểm tra.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/saas/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__saas_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/saas/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Expire/grace event via outbox with idempotency.
2. Scheduler chuyển trạng thái dựa Clock và transactional update; ghi audit/event, chạy lại an toàn.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Job chạy hai lần không tạo hai transition hoặc hai invoice.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Job chạy hai lần không tạo hai transition hoặc hai invoice

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Job retry không thay trạng thái sai.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B04-10` — Quota and expiry tests

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `saas` · **Phụ thuộc:** `B03-12` · **Test IDs:** T14

**1) Bối cảnh và mục tiêu nghiệp vụ**

Quota/expiry cần đo ở DB transaction vì request cạnh tranh.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/saas/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B04-10.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** shop A/B boundary, concurrent quota, expiration under load.
2. Test staff/unit concurrent quota, expiry/grace, downgrade, old order operations với fixtures shop A/B.
3. **Quy tắc phase (khi liên quan):** Quota concurrency phải atomic; hết hạn gói không cấm trả đồ, hoàn ký quỹ, đối soát đơn hiện có.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T14 cùng các test quota pass; không bị xóa dữ liệu khi hạn mức giảm.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T14 cùng các test quota pass; không bị xóa dữ liệu khi hạn mức giảm
- **Đối chiếu regression:** T14 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T14 + SUB-02 pass.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F3, SUB-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b05"></a>
## B05 — Catalog, variants, bundles và media

**Stage:** BACKEND · **Mục tiêu:** Category/Product/Variant/Bundle/media; dữ liệu sản phẩm lịch sử không biến mất · **Phase trước:** B04.

### A. Luồng nghiệp vụ / phạm vi

Một Product có thể được thuê và/hoặc bán. Product Variant mô tả lựa chọn size/màu; tài sản thuê thật sẽ tạo RentalUnit riêng ở phase Inventory.

Nhân viên nhập tên, mô tả, số đo, ảnh, combo; khách chỉ nhìn thấy dữ liệu đã publish thuộc `/shop/{slug}`. Chỉnh thông tin hiện tại không được thay bản snapshot trong đơn cũ.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** categories; products; product_variants; garment_bundles; bundle_components; product media and versioned snapshots.
- **Bất biến bắt buộc:** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
- **Điều kiện kết thúc phase:** CRUD/visibility/search/bundle snapshots; image access bảo vệ theo tenant

### Phối hợp BE ↔ FE theo vertical slice

Theo `B05-02/03/07`, làm `F02-04/05` và `F03-02/03`; ưu tiên storefront listing thật, không chờ toàn bộ B06/B07.

### C. Hướng dẫn từng task

### `B05-01` — Category hierarchy CRUD

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Danh mục hỗ trợ shop chia trang phục thuê/bán để khách lọc, không làm mất sản phẩm khi danh mục thay đổi.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/catalog/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/catalog/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** tree category, sort order, filter is_active, tenant scope.
2. CRUD categories shop-scoped, parent relation, sort/order, normalize name, chặn cycle cây, tính inactive/archived.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Xóa danh mục còn product không cascade xóa sản phẩm; shop A không thêm category parent shop B.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Xóa danh mục còn product không cascade xóa sản phẩm; shop A không thêm category parent shop B

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Shop A category không hiện ở B.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-02` — Product aggregate CRUD

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một mẫu áo dài là Product chung; variant phân biệt size/màu; flags rental/sale độc lập.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/catalog/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B05-02.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** SKU, title, description, sale/rental mode, status.
2. Model product SKU/name/description/categories/status/supportsRental/supportsSale, validate shop ownership, media refs; CRUD.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không tạo Product cả supportsRental và supportsSale false; archive không phá booking lịch sử.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không tạo Product cả supportsRental và supportsSale false; archive không phá booking lịch sử

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Product validation/duplicate scoped SKU.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-03` — Variants theo size/màu

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Variant xác định lựa chọn size/màu khi khách thuê hoặc mua; có thể khác giá và tồn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `catalog/internal/{web,application,domain,infrastructure}/` | Catalog entities, request/response DTO, CRUD/query và lịch sử tham chiếu. |
| `backend/src/test/java/com/dipxinh/catalog/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Variants, unique variant SKU per shop, attributes.
2. Tạo unique variant within product, labels, optional SKU, size/color/options; kiểm status và consistency with product.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không có duplicate variant size+màu trong cùng product; variant shop khác không được đính vào product.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không có duplicate variant size+màu trong cùng product; variant shop khác không được đính vào product

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Select variant đúng type and inventory link.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-04` — Sizes + measurement metadata

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Thông số ngực/eo/dài giúp khách chọn size và chỉnh sửa, không phải AI tự động kết luận phù hợp.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `catalog/internal/{web,application,domain,infrastructure}/` | Catalog entities, request/response DTO, CRUD/query và lịch sử tham chiếu. |
| `backend/src/test/java/com/dipxinh/catalog/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Size guide, garment measurements, customer measurements privacy.
2. Định nghĩa measurement fields với đơn vị (cm), valid ranges, size guide, metadata nullable; version/edit trace.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đầu vào kích thước âm/sai đơn vị bị reject; UI công bố được bảng size mà không yêu cầu AI.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đầu vào kích thước âm/sai đơn vị bị reject; UI công bố được bảng size mà không yêu cầu AI

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Frontend truy vấn được size metadata.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-05` — Ảnh sản phẩm upload

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ảnh sản phẩm cần khách xem công khai, ảnh biên bản/AI sau này không được để cùng quyền truy cập.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/catalog/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/catalog/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Private/public media policy, MIME/size validation, object storage adapter.
2. Chốt storage adapter object key, content-type/size validation, pre-signed upload nếu cần, thumbnails/public policy, cleanup orphan.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Chỉ upload ảnh hợp lệ; object shop A không được ghi vào prefix shop B; không lộ secret storage.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Chỉ upload ảnh hợp lệ; object shop A không được ghi vào prefix shop B; không lộ secret storage

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Upload/replace/delete không xem ảnh tenant khác.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-06` — Product listing/admin search

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên cần tìm nhanh theo tên/SKU/trạng thái để nhập QR và điều chỉnh kho.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/catalog/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/catalog/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Paging, filtering, availability flags, indexed query.
2. Pagination/filter category, status, rental/sale, text search; sort ổn định, index shop_id, searchable fields.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Query 1000 products phân trang ổn định, không trả product shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Query 1000 products phân trang ổn định, không trả product shop khác

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Phân trang ổn định, bảo vệ suspended product.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-07` — Storefront public product API

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Storefront riêng `/shop/{slug}` chỉ công bố sản phẩm được publish và thuộc shop hoạt động.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/catalog/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/catalog/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** GET /storefront/shops/{slug}/products/{id} visibility/safe data.
2. API public shop branding/categories/products/variants/media, hide drafts/disabled units/PII, cache strategy.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Anonymous không truy xuất sản phẩm unpublished bằng ID; shop suspended có hành vi public rõ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Anonymous không truy xuất sản phẩm unpublished bằng ID; shop suspended có hành vi public rõ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Chỉ published product, không lộ internal cost.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-08` — Garment bundle aggregate

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Combo thuê gồm nhiều variant, có thể cần đổi thành phần; lịch pickup/return chung.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/catalog/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B05-08.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Bundle header, components variant + quantity, manual substitutions.
2. GarmentBundle và BundleComponents count/variant, owner constraints, rules optional/required substitution; snapshot khi booking.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Combo chứa variant đã archive hoặc khác shop bị chặn; thay cấu hình combo không sửa đơn cũ.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Combo chứa variant đã archive hoặc khác shop bị chặn; thay cấu hình combo không sửa đơn cũ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Invalid variant from other shop rejected.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-09` — Bundle price/availability preview

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Combo hiển thị giá tham khảo nhưng chỉ khả dụng nếu đủ từng loại QR tại cùng khoảng thuê.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/catalog/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Snapshot combo line prices, check component availability.
2. Quote availability theo thời gian và từng bundle component, cùng pickup/return + buffers, không lock ở bước preview.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một món thiếu QR làm bundle không sẵn sàng; preview không được hiểu là hold cam kết.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một món thiếu QR làm bundle không sẵn sàng; preview không được hiểu là hold cam kết

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Kết quả có lý do unavailable, không nhầm kho bán.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-10` — Import product/variant basic CSV

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop nhiều sản phẩm có thể import CSV để tránh gõ tay; CSV lỗi không tạo dữ liệu rác.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/catalog/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Schema validation, preview errors, idempotent import mode.
2. CSV schema header/version, validate row, duplicate SKU, dry-run error report, transaction policy all-or-partial explicit.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- File 100 dòng có 3 lỗi cho kết quả rõ dòng nào thất bại; tránh import trùng khi gửi lại.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** File 100 dòng có 3 lỗi cho kết quả rõ dòng nào thất bại; tránh import trùng khi gửi lại

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** CSV mẫu 2 shop không cross tenant.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-11` — Catalog soft archive policy

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Sản phẩm đã có đơn không thể xóa vật lý nếu làm mất lịch sử hóa đơn/giá.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/catalog/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/catalog/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Hide/archive, không hard-delete references historical orders.
2. Archive/unpublish semantics, prohibit deletion linked variant/unit/order, retain historical names/snapshots.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Ẩn product khỏi storefront nhưng order cũ hiển thị tên/giá tại lúc đặt.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Ẩn product khỏi storefront nhưng order cũ hiển thị tên/giá tại lúc đặt

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Rental order history vẫn đọc được snapshot.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B05-12` — Catalog API OpenAPI/tests

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `catalog` · **Phụ thuộc:** `B04-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Catalog được FE dùng xuyên nhiều màn; contract và rule truy cập phải đủ rõ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/catalog/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B05-12.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** CRUD RBAC + errors + slug public tests.
2. OpenAPI CRUD/list/public, test validation, ownership, status, bundle, upload; fixtures A/B.
3. **Quy tắc phase (khi liên quan):** SKU/variant/shop unique đúng scope; lịch sử đơn dùng snapshot, archive không làm mất tham chiếu.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không thể truy vấn sản phẩm/ảnh private của shop B qua public/admin endpoints.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không thể truy vấn sản phẩm/ảnh private của shop B qua public/admin endpoints

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Integration suite xanh.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B3; SQL categories/products/variants/bundles; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b06"></a>
## B06 — Inventory QR và stock bán

**Stage:** BACKEND · **Mục tiêu:** RentalUnit QR theo vật lý; SaleStock theo biến thể, InventoryMovement bất biến · **Phase trước:** B05.

### A. Luồng nghiệp vụ / phạm vi

Áo dài cho thuê quản lý từng chiếc bằng **QR vật lý**; đầm bán quản lý **số lượng theo variant**. Đây là hai kho khác nhau, không lấy 5 QR thuê cộng vào tồn bán.

Bất kỳ nhập, xuất, chuyển mục đích hay điều chỉnh nào đều phải để lại movement/audit; đơn thuê đang hiệu lực và trạng thái giặt/hỏng quyết định khả dụng.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** rental_units(shop_id,variant_id,qr_token,condition); sale_stock(shop_id,variant_id,quantity_on_hand); inventory_movements; unit_unavailability(expected_ready_at,actual_ready_at).
- **Bất biến bắt buộc:** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
- **Điều kiện kết thúc phase:** QR unique, movements auditable, sale stock không âm, readiness query đúng

### Phối hợp BE ↔ FE theo vertical slice

Theo `B06-04/11`, làm `F02-06`, availability display `F02-07`; không trộn QR physical và stock sale.

### C. Hướng dẫn từng task

### `B06-01` — RentalUnit aggregate

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một áo dài vật lý có QR riêng; 10 chiếc cùng size không thể thay nhau khi đã có lịch thuê.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/inventory/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B06-01.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** physical QR opaque unique, status, condition, source variant.
2. Model rental_units shop_id+variant_id+opaque QR+physical status, unique QR, code display và lifecycle nhập/loại bỏ.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hai rental unit không có cùng QR; unit đang booking không thể xóa để né constraint.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai rental unit không có cùng QR; unit đang booking không thể xóa để né constraint

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Một QR chỉ map một unit, không lộ PII.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-02` — QR generate và label payload

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

QR dán lên trang phục phải an toàn: nếu lộ/scan không được làm lộ tên khách hay payment.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `inventory/internal/{web,application,domain,infrastructure}/` | QR/unit/stock read & write operations, repository/query đảm bảo nguyên tử. |
| `backend/src/test/java/com/dipxinh/inventory/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** CSPRNG unique, mã hóa payload không chứa customer PII.
2. Sinh opaque unguessable token, render printable label; scan endpoint chỉ cho staff được phân quyền; optional regenerate policy.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Người ngoài scan URL/QR không lấy được PII; rotate QR không gây thất lạc lịch sử allocation.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Người ngoài scan URL/QR không lấy được PII; rotate QR không gây thất lạc lịch sử allocation

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Scan không suy ra dữ liệu khách từ QR.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-03` — QR unit import/batch

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop mới nhập hàng loạt 50 QR cần quy trình sinh, in, đối chiếu số lượng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/inventory/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Nhập nhiều units, validate duplicate, render data for labels.
2. Batch create per variant, validate quota, unique token, export print labels/CSV; rollback clear on partial error.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Nhập 50 unit tạo chính xác 50 QR khác nhau; vượt quota không tạo nửa lô.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Nhập 50 unit tạo chính xác 50 QR khác nhau; vượt quota không tạo nửa lô

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Nhập 20 units không trùng QR.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-04` — Rental unit list/scan API

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên quét QR để lấy thông tin món, lịch, khả dụng và tình trạng nhưng chỉ trong shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/inventory/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/inventory/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Search QR secure, filtering by condition and shop.
2. GET/scan normalized QR, filter by shop/role, response condition/current booking safe fields; audit scans nhạy cảm.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Scan QR không tồn tại trả 404; staff shop A scan QR shop B không lộ mô tả chi tiết.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Scan QR không tồn tại trả 404; staff shop A scan QR shop B không lộ mô tả chi tiết

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Scan shop B từ A bị từ chối.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-05` — SaleStock aggregate

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** S01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hàng bán chỉ quản lý số lượng mỗi variant; không gán QR từng chiếc như đồ thuê.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `inventory/internal/domain/SaleStock.java` | Định nghĩa on_hand/reserved/available và invariants không âm; qty integer, scoped theo shop+variant. |
| `inventory/internal/infrastructure/persistence/SaleStockRepositoryAdapter.java` | Atomic conditional UPDATE/row lock cho trừ/giữ số lượng; không read-then-write racy. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** on_hand, reserved, available; semantics sau B00.
2. Model sale_stock(shop,variant,quantity_on_hand, reserved, version), uniqueness, checks không âm; reconcile from movements.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không xuất hiện hai dòng stock cùng variant; `available` không thể âm khi concurrent checkout.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không xuất hiện hai dòng stock cùng variant; `available` không thể âm khi concurrent checkout
- **Đối chiếu regression:** S01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** DB check stock 0+, available=on_hand-reserved.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-06` — Stock movements immutable

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** S04

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mọi nhập/xuất/điều chỉnh stock phải truy được nguyên nhân khi có chênh lệch.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/inventory/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** IN/OUT/ADJUST/TRANSFER/RESERVE? theo thiết kế; actor reason.
2. Append-only inventory_movements với quantity signed/operation/reference/actor/idempotency; transaction cập nhật snapshot stock.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Retry transaction không tạo hai OUT; có thể truy nguồn một lần trừ stock về sale order cụ thể.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Retry transaction không tạo hai OUT; có thể truy nguồn một lần trừ stock về sale order cụ thể
- **Đối chiếu regression:** S04 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Mọi thay đổi tồn kho có audit source.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-07` — Sale stock adjustments

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** S04

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi kiểm kê shop có thể sửa số đếm nhưng không được sửa trực tiếp `quantity_on_hand` bỏ qua audit.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/inventory/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Manager authorized correction with reason & idempotency.
2. POST adjustment với reason, old/new quantity, staff permission, row lock, ledger movement.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một điều chỉnh giữ invariants và có dấu vết; không chấp nhận quantity âm hay phép sửa shop khác.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một điều chỉnh giữ invariants và có dấu vết; không chấp nhận quantity âm hay phép sửa shop khác
- **Đối chiếu regression:** S04 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Concurrent adjustment không sai on_hand.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-08` — Rental-to-sale conversion

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** INV-02

**1) Bối cảnh và mục tiêu nghiệp vụ**

Chuyển chiếc QR không còn cho thuê sang hàng bán phải bảo đảm không có nghĩa vụ thuê đang hiệu lực.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/inventory/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Check no active allocations/obligations before transfer.
2. Kiểm active allocations và unreturned obligations, chuyển unit state archived/sold, cộng sale_stock qua movement trong 1 transaction.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Unit có booking tương lai/đang thuê bị từ chối chuyển; transaction lỗi không đổi cả hai kho.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Unit có booking tương lai/đang thuê bị từ chối chuyển; transaction lỗi không đổi cả hai kho
- **Đối chiếu regression:** INV-02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** INV-02 pass; conversion atomically logged.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-09` — Unit physical conditions

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** T05;T06

**1) Bối cảnh và mục tiêu nghiệp vụ**

Unit có tình trạng AVAILABLE, NEEDS_CLEANING, DAMAGED, MAINTENANCE... không đơn thuần có/không.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/inventory/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** AVAILABLE/CLEANING/DAMAGED etc và catalog status tách biệt.
2. Xây physical condition state machine, actor/reason, transition audit, trạng thái lọc candidate booking.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Unit DAMAGED không hiện là sẵn sàng dù không có active allocation.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Unit DAMAGED không hiện là sẵn sàng dù không có active allocation
- **Đối chiếu regression:** T05, T06 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Bad/damaged không khả dụng cho booking.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-10` — Unavailability and expected ready

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** T05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đồ cần giặt/chỉnh sửa sẽ sẵn sàng theo `ExpectedReadyAt`, chỉ chốt khi kiểm tra `ActualReadyAt`.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `inventory/internal/{web,application,domain,infrastructure}/` | QR/unit/stock read & write operations, repository/query đảm bảo nguyên tử. |
| `backend/src/test/java/com/dipxinh/inventory/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** maintenance window, expected_ready_at, actual_ready_at.
2. Lưu unit_unavailability reason/window/expected/actual; có thể block bất thường chồng booking tương lai và flag conflict.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không silently xóa block khi hết expected; sẵn sàng thực tế chỉ sau inspection hợp lệ.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không silently xóa block khi hết expected; sẵn sàng thực tế chỉ sau inspection hợp lệ
- **Đối chiếu regression:** T05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không allocation mới vào physical block.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-11` — Unit availability read model

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** T05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Lịch khả dụng phải kết hợp allocation hiệu lực, khoảng đệm thuê và các block tình trạng vật lý.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/inventory/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/inventory/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Availability windows combine allocation and readiness policy.
2. Build query read model by variant/date/shop, exclude active allocations, check unavailability, return partial count và candidate units.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Unit bị hỏng không được book; lịch sát nhau [start,end) hợp lệ nếu thoả buffer.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Unit bị hỏng không được book; lịch sát nhau [start,end) hợp lệ nếu thoả buffer
- **Đối chiếu regression:** T05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Rõ lý do not ready và display time.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B06-12` — Inventory idempotency/concurrency suite

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `inventory` · **Phụ thuộc:** `B05-12` · **Test IDs:** S01;S02

**1) Bối cảnh và mục tiêu nghiệp vụ**

Race giữa điều chỉnh stock, giữ QR và chuyển mục đích phải có test DB thật.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/inventory/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B06-12.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** QR collision, stock adjust double submit, tenant violation.
2. Test transaction lock, unique QR, repeated movement, negative stock, status update concurrency, edge time intervals.
3. **Quy tắc phase (khi liên quan):** Tách tồn bán qty khỏi QR vật lý; movement bất biến; negative stock và double movement bị chặn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không double-decrement, không duplicate movements, không giao cùng QR cho hai booking.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không double-decrement, không duplicate movements, không giao cùng QR cho hai booking
- **Đối chiếu regression:** S01, S02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No duplicate QR, no negative sale stock.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B1/B2/B4; INV-01/02; SQL rental_units/sale_stock; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b07"></a>
## B07 — Pricing, quotes và policy snapshots

**Stage:** BACKEND · **Mục tiêu:** Versioned policy và quote snapshot; Java BigDecimal, giá server là nguồn sự thật · **Phase trước:** B06.

### A. Luồng nghiệp vụ / phạm vi

Khách có thể hỏi thuê ngày sự kiện khác ngày lấy và trả đồ. Giá tính theo chính sách shop, ngày thêm/đợt cao điểm/combo; ký quỹ là khoản bảo đảm hoàn lại, không phải doanh thu.

Báo giá tạm phải được tính lại bằng BE lúc chốt; hợp đồng lưu snapshot giá và policy để sau này không thay đổi khi shop sửa bảng giá.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** rental_price_policies; immutable quote breakdown + policy version + price snapshot.
- **Bất biến bắt buộc:** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
- **Điều kiện kết thúc phase:** BigDecimal, snapshot, cancellation rule version và quote regression pass

### Phối hợp BE ↔ FE theo vertical slice

Sau `B07-05` tích hợp pricing/date picker `F03-04/05`; giá và cọc chỉ do BE tính, không đặt quy tắc ở client.

### C. Hướng dẫn từng task

### `B07-01` — RentalPricePolicy design

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop định giá thuê theo gói/ngày thêm/mùa cao điểm, có thể thay theo thời điểm nhưng đơn cũ giữ giá.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Price base/unit/day, extra day, season dates, bundles theo shop.
2. Design rental_price_policy version/effective dates and pricing components, shop ownership and validity; ADR day-based vs 24h.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hai policy active cùng effective range cần precedence rõ; không hardcode giá theo demo.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai policy active cùng effective range cần precedence rõ; không hardcode giá theo demo

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Policy version và effective dates.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-02` — Pure rental price calculator

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Giá thuê là kết quả của hàm thuần từ variant, ngày thuê và chính sách, thuận tiện unit test.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Java BigDecimal, hỗ trợ 2 mode quy đổi ngày thuê `ROLLING_24H` và `CALENDAR_SLOT` (4A), price quote breakdown, rounding timezone.
2. Implement BigDecimal calculator with base package (tự chọn gói hợp lệ rẻ nhất 1/3/5 ngày), extra days, `late_return_grace_minutes` (mặc định 60 phút, vượt ngưỡng mới tính block 24h ceil), peak/date windows, quantity/discount/tax if selected.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một input cố định luôn ra cùng amount/breakdown; không phụ thuộc DB/Clock ngầm.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một input cố định luôn ra cùng amount/breakdown; không phụ thuộc DB/Clock ngầm

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Unit tests boundary 0/1/2 ngày và ngày cao điểm.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-03` — Pickup/return window and buffer

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách quan tâm ngày sự kiện nhưng shop cần thời điểm nhận/trả + thời gian chuẩn bị.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Parse `ROLLING_24H` vs `CALENDAR_SLOT` rule as configurable policy (4A), validate `pre_pickup_buffer` (khi có `Alteration` — 8A) và `post_return_buffer` (`R6A`).
2. Validate pickup<return, event date, lead time, `block_start_at = pickup_at - pre_pickup_buffer` (khi có sửa số đo) và `block_end_at = return_due_at + post_return_buffer`; timezone shop and daylight edge tests.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Khoảng thuê âm/trùng thời gian xử lý, lịch adjacent qua half-open không trùng nếu đủ buffer.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Khoảng thuê âm/trùng thời gian xử lý, lịch adjacent qua half-open không trùng nếu đủ buffer

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Quote tính đúng timezone, buffer không thu ẩn.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-04` — Bundle and quantity quote

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Combo có thành phần linh hoạt; số lượng nhiều ảnh hưởng tổng tiền nhưng không vượt khả dụng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Combo reduction, group order share times.
2. Line item price * qty, bundle pricing order, replace component repricing; breakdown exact rounding.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Giảm 1 component thay báo giá đúng; không bị áp dụng discount hai lần.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Giảm 1 component thay báo giá đúng; không bị áp dụng discount hai lần

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Sum components equals quote total.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-05` — Rental quote API

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

FE chỉ hiển thị giá dự kiến; BE cần API quote tính lại theo policy hiện hành.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/pricing/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** POST /quotes (pricing preview) with status expiry/snapshot.
2. Request variant/bundle/pickup/return/quantity, validate public shop and input; trả line breakdown, price expiry/version.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Client sửa total thành 1 VND không làm backend checkout/booking lấy giá đó.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Client sửa total thành 1 VND không làm backend checkout/booking lấy giá đó

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No side effect booking, non-mutating.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-06` — Policy snapshot persistence

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi khách đã xác nhận giá, shop sửa policy không được làm hợp đồng thay đổi đột ngột.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Serialize fee+cancel+tax/discount placeholders, version/hash.
2. Persist agreed amounts, policy version, cancellation terms và components snapshot vào order/line, immutable until amendment.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Sửa policy sau booking: GET đơn cũ vẫn ra agreed price và rule hủy ban đầu.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Sửa policy sau booking: GET đơn cũ vẫn ra agreed price và rule hủy ban đầu

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Updating policy không sửa quote/order đã confirm.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-07` — Cancellation/change fee calculator

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** T12

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đổi ngày/hủy thuê có thể phát sinh phí theo snapshot chính sách của chính đơn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/pricing/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Configurable policies, reason and effective clock.
2. Pure calculator for cancellation windows, amendment delta, role-approved override/reason; no hidden mutating stored snapshot.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đổi lịch thất bại không ghi thêm fee; cùng điều kiện phát sinh mức phí nhất quán.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đổi lịch thất bại không ghi thêm fee; cùng điều kiện phát sinh mức phí nhất quán
- **Đối chiếu regression:** T12 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Same snapshot used on amendment.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-08` — Deposit amount policy

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** PAY-01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tiền ký quỹ tách khỏi tiền thuê, là khoản bảo đảm hoàn lại khi trả đủ đồ và đối soát.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/pricing/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Deposit per unit/variant/order with configured cap cho cả combo và đơn thuê nhóm, cộng quyền `DEPOSIT_OVERRIDE` (5A).
2. Deposit policy by variant/bundle/group-order cap, display estimate, snapshot, rounding, Manager/Owner manual `DEPOSIT_OVERRIDE` với reason + audit bắt buộc.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Quote tách `rental_total`, `advance`, `balance`, `deposit`, không gộp deposit vào revenue.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Quote tách `rental_total`, `advance`, `balance`, `deposit`, không gộp deposit vào revenue
- **Đối chiếu regression:** PAY-01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Deposit segregated from rental revenue.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-09` — Sale price snapshot

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** S03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đơn bán chốt giá vào lúc checkout, catalog sửa sau đó không được tác động đơn đã đặt.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/pricing/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__pricing_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/pricing/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Price list/discount freeze per sale order line, prevent client price tamper.
2. Define sale unit price snapshot, promotions/tax/shipping if enabled, backend-only totals; BigDecimal.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Khách gửi unit_price tùy ý bị bỏ qua/từ chối; sửa giá sản phẩm sau checkout không sửa sale order.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Khách gửi unit_price tùy ý bị bỏ qua/từ chối; sửa giá sản phẩm sau checkout không sửa sale order
- **Đối chiếu regression:** S03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Checkout charge equals backend calculated quote.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B07-10` — Price authority and audit tests

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `pricing` · **Phụ thuộc:** `B06-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Phân quyền ai được chỉnh giá, ai được giảm phí cần audit để tránh gian lận.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/pricing/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B07-10.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Access permission, invalid rate, rounding, changed policy.
2. Test override unauthorized, rounding, stale quote, cross-shop policy, snapshot read-only; compare examples.
3. **Quy tắc phase (khi liên quan):** Giá tính phía server dùng BigDecimal; quote snapshot immutable; thay đổi policy không đổi giá đơn đã chốt.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff không thể giảm tiền bằng body tampering; record override có actor/reason/time.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff không thể giảm tiền bằng body tampering; record override có actor/reason/time

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No staff without rights can silently change price.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E1/E3, PRC-01/02; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b08"></a>
## B08 — Rental Booking, hold và phân bổ QR

**Stage:** BACKEND · **Mục tiêu:** Active hold/confirm gán QR vật lý, GiST exclusion, cancellation/reschedule nguyên tử · **Phase trước:** B07.

### A. Luồng nghiệp vụ / phạm vi

Ví dụ shop có 2 chiếc size M với QR `Q-01` và `Q-02`. Hai khách yêu cầu thuê cùng kỳ: mỗi active hold/confirmed phải **gắn QR cụ thể**. PostgreSQL GiST EXCLUDE là hàng rào cuối để chống hai lịch hiệu lực chồng nhau trên một chiếc.

Đơn `PENDING_REVIEW` chưa giữ QR; đơn đủ điều kiện tạo HELD có TTL. Thay QR/đổi lịch phải nguyên tử: lỗi giữa chừng giữ nguyên quyền thuê cũ. Không xác nhận hold đã hết hạn.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** rental_orders; rental_order_items; reservation_holds(expires_at); rental_allocations(rental_unit_id,booked_window,status); order_amendments.
- **Bất biến bắt buộc:** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
- **Điều kiện kết thúc phase:** T01–T03, T12 và concurrency tests pass; quyền thuê không trùng QR

### Phối hợp BE ↔ FE theo vertical slice

Sau `B08-13/14/17` tích hợp `F03-05/06`, `F02-08/09`; test race confirm/expire, QR 409 qua FE ngay.

### C. Hướng dẫn từng task

### `B08-01` — Rental order and order items

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đơn thuê chứa nhiều item nhưng có cùng pickup_at và return_due_at; trạng thái đơn độc lập từng QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/booking/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B08-01.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Aggregate states, pickup/return shared, price snapshots, shop scope.
2. Define rental_orders/order_items with source, pickup, due, event, quote snapshot, statuses, shop scope.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không tạo order trống; order nhiều item có một hạn trả hợp đồng đúng C5.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không tạo order trống; order nhiều item có một hạn trả hợp đồng đúng C5

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Create order pending with valid items.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-02` — Customer profile scope

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách có thể mua/thuê ở nhiều shop, CustomerProfile theo shop và không phải shop Staff.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `booking/internal/{web,application,domain,infrastructure}/` | Use cases cho hold/booking/reallocation, persistence và error mapping. |
| `backend/src/test/java/com/dipxinh/booking/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer profile per shop, contact, consent minimal PII.
2. Tạo customer_profiles with contact/measurement minimum, link AppUser nullable policy, privacy access per owner and customer.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Khách shop A không xem hồ sơ shop B dù cùng email; không expose PII public endpoint.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Khách shop A không xem hồ sơ shop B dù cùng email; không expose PII public endpoint

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không leak customer shop A sang B.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-03` — Hybrid approval policy

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** BKG-01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hybrid Booking: ca đơn giản có thể tự hold, ca nhóm/chỉnh sửa cần nhân viên xem trước.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/booking/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Auto hold simple (`≤ auto_hold_max_items`, mặc định 5 món, không sửa đồ phức tạp) vs `PENDING_REVIEW` complex alteration/group + thao tác `STAFF_REVIEW_HOLD` (60–120 phút) trên Dashboard (2A).
2. Decision policy by item count/alteration/delivery; đơn khách mới gửi `PENDING_REVIEW` chưa khóa QR, nhưng khi Staff tiếp nhận tư vấn có thể bấm `STAFF_REVIEW_HOLD` khóa tạm bộ QR chờ khách cọc.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- PENDING_REVIEW không giữ QR; khách biết cần chờ duyệt; auto chỉ khi đủ rule.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** PENDING_REVIEW không giữ QR; khách biết cần chờ duyệt; auto chỉ khi đủ rule
- **Đối chiếu regression:** BKG-01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Pending review không reserve QR.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-04` — Eligibility validation

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đủ stock số lượng chưa bảo đảm đủ QR đúng lịch, physical state và subscription.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/booking/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Check time, buffer, subscription, unit physical readiness.
2. Validate active shop, rental variant, quote, dates, buffer, unit physical blocks, customer constraints before mutation.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Unit DAMAGED hoặc chưa ready không hợp lệ; thiếu entitlement không tạo hold.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Unit DAMAGED hoặc chưa ready không hợp lệ; thiếu entitlement không tạo hold
- **Đối chiếu regression:** T05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 409 with business reason when invalid.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-05` — ReservationHold lifecycle

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T02

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hold chỉ tạm giữ quyền thuê trong thời gian TTL có thể cấu hình, không có nghĩa thanh toán đã verified.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__booking_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/booking/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Hold 2 chặng `AWAITING_TRANSFER` (15p, tối đa +1 lần 15p) → `AWAITING_VERIFICATION` theo giờ làm việc shop khi khách báo đã chuyển khoản (1A), cùng `CONFIRMED`, `EXPIRED`, `CANCELLED`.
2. Model hold `hold_stage`, `expires_at`, status, extend policy, rate-limit chặn tài khoản báo chuyển khoản khống quá ngưỡng (mặc định 2 lần), transition and expire; hold lifecycle transaction. Also support Manager/Owner `CANCEL_NO_SHOW` (có log liên hệ) khi quá `pickup_at + pickup_no_show_hours` (3A).
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hold đã EXPIRED không thể confirm; job expire/retry không giải phóng hai lần.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hold đã EXPIRED không thể confirm; job expire/retry không giải phóng hai lần
- **Đối chiếu regression:** T02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không xác nhận hold expired.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-06` — RentalAllocation per QR

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khác hệ thống đặt chỗ theo số lượng: từng item phải gán RentalUnit QR cụ thể ngay khi hold/confirm.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/booking/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Choose specific unit and insert allocation in same transaction.
2. Implement rental_allocations(orderItemId,rentalUnitId,booked_window,status,holdId), unique per item and correct qty.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một đơn thuê 3 áo có đúng 3 unit IDs khác nhau; không tồn tại allocation lơ lửng chỉ có quantity.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một đơn thuê 3 áo có đúng 3 unit IDs khác nhau; không tồn tại allocation lơ lửng chỉ có quantity
- **Đối chiếu regression:** T01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Hold always records QR physical unit.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-07` — GiST exclusion constraint test

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T01

**1) Bối cảnh và mục tiêu nghiệp vụ**

PostgreSQL exclusion constraint là hàng rào cuối khi hai transaction chọn cùng QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__rental_allocation_exclusion.sql` | CREATE EXTENSION btree_gist; EXCLUDE gist trên (shop_id, rental_unit_id, booked_window &&) WHERE HELD/CONFIRMED. |
| `backend/src/test/java/com/dipxinh/booking/RentalAllocationConcurrencyIT.java` | Dùng PostgreSQL Testcontainers + 2 transaction đồng thời; assert 1 success/1 conflict 409 và không có hold mồ côi. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** btree_gist, tstzrange half-open, active allocation predicates.
2. Create btree_gist, GiST EXCLUDE(shop_id WITH =, rental_unit_id WITH =, booked_window WITH &&) partial HELD/CONFIRMED.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T01: hai insert overlap chỉ một commit; lịch adjacent [start,end) không false-conflict.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T01: hai insert overlap chỉ một commit; lịch adjacent [start,end) không false-conflict
- **Đối chiếu regression:** T01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Two overlapping requests one 409.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-08` — Algorithm concurrent unit selection

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một booking 2 chiếc phải chọn được nguyên bộ hoặc không giữ chiếc nào; không thể để hold nửa vời.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__booking_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/booking/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Consistent lock order, transaction retry on safe conflicts, no long lock.
2. Define candidate selection order deterministic, SELECT FOR UPDATE SKIP LOCKED/locking policy, insert all allocations inside transaction, retry bounded.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hai khách giữ cùng tồn cuối → one 201 and one 409; transaction rollback không còn hold/order orphan.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai khách giữ cùng tồn cuối → one 201 and one 409; transaction rollback không còn hold/order orphan
- **Đối chiếu regression:** T01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Stable under 20 concurrent requests.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-09` — Expire stale holds job

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T02

**1) Bối cảnh và mục tiêu nghiệp vụ**

TTL hết hạn cần giải phóng allocations để người sau đặt, kể cả khách không mở trình duyệt.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__booking_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/booking/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Transaction expire eligible holds, release allocations, outbox.
2. Scheduled batch find expired active holds, row lock, update allocation status and outbox, idempotent intervals.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hold A hết hạn cùng lúc B đặt không cho xác nhận A muộn và không cấp hai QR.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hold A hết hạn cùng lúc B đặt không cho xác nhận A muộn và không cấp hai QR
- **Đối chiếu regression:** T02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Expired hold frees unit exactly once.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-10` — Race confirm vs expire

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T02

**1) Bối cảnh và mục tiêu nghiệp vụ**

Confirm và expire cạnh tranh là tình huống kinh điển gây overbooking nếu chỉ check trước transaction.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__booking_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/booking/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Correct lock/check expires_at on confirm.
2. Serialize transitions with hold lock/compare current time, check verified payment/manual approval condition, update hold+allocation+order.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T02: đúng hạn được confirm theo policy; quá hạn không resurrect slot hay ghi hai state.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T02: đúng hạn được confirm theo policy; quá hạn không resurrect slot hay ghi hai state
- **Đối chiếu regression:** T02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Late confirm blocked deterministically.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-11` — Reservation extension controlled

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Gia hạn giữ chỗ quá nhiều làm khóa hàng vô hạn, phải có giới hạn và check conflicting policies.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/booking/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Extension count and TTL policy; no unauthorized future holds.
2. Define max extensions/TTL, authorization, lock hold, new expiry and audit, reject expired and over-limit.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hai extend cùng lúc không tăng counter hai lần; không gia hạn hold đã bị cancel/expired.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai extend cùng lúc không tăng counter hai lần; không gia hạn hold đã bị cancel/expired

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Rate/TTL enforced without overlap.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-12` — Confirm order manually/auto

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Xác nhận chỉ sau duyệt hoặc điều kiện tiền thực thu, không dựa ảnh chuyển khoản khách gửi.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/booking/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Payment conditions and approval, atomically confirm allocations.
2. Check held allocations still valid, payment VERIFIED where required, policy and staff permission; atomic CONFIRMED; snapshot.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một booking PENDING_REVIEW không được auto confirm nếu chưa có QR hoặc chưa đủ điều kiện.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một booking PENDING_REVIEW không được auto confirm nếu chưa có QR hoặc chưa đủ điều kiện

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** order CONFIRMED consistent with hold.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-13` — Rental request public API

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách gửi yêu cầu thuê trên `/shop/{slug}` không được tự đặt shopId khác, unitId tùy ý.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/booking/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer creates booking by slug and receives status.
2. API quote/request/hold/status, map slug to shop, authenticated/guest policy ADR, validation, idempotency.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Request sửa body unitId khác shop trả 403/409; không tạo duplicate order khi retry.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Request sửa body unitId khác shop trả 403/409; không tạo duplicate order khi retry

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Input cannot select QR or price client-side.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-14` — Shop order admin read/search

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên cần tìm đơn theo ngày nhận, chờ duyệt, sắp quá hạn và tình trạng QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/booking/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Search by date/status/customer/QR with scope.
2. List/filter/paging orders per shop, detail items QR when authorized, customer/contact protection and sort by due.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff shop B không thấy booking shop A; query theo hạn trả không bỏ sót partial return.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff shop B không thấy booking shop A; query theo hạn trả không bỏ sót partial return

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Correct pagination and permission.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-15` — Atomic QR reallocation

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi QR hỏng bất ngờ cần chuyển sang QR khác mà không mất quyền thuê cũ nếu thay mới thất bại.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/booking/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Full replacement in 1 transaction, snapshot/audit reason.
2. Transaction lock old/new allocations, validate candidate and interval, create new then retire old safely, log reason/audit.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T03: candidate mới bị người khác giữ → rollback, QR cũ và hợp đồng giữ nguyên.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T03: candidate mới bị người khác giữ → rollback, QR cũ và hợp đồng giữ nguyên
- **Đối chiếu regression:** T03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** If new set fails, old allocation remains.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-16` — Order changes: size/variant

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách đổi size hoặc thêm/bớt trang phục phải tính lại giá và gán lại toàn bộ QR liên quan.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/booking/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Create amendment records with price adjustment, audit.
2. OrderAmendment proposal→staff approval→atomic changes, quote difference, allocation reassignment, snapshot history.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đổi từ size M sang L hết hàng: order cũ/giá/QR vẫn intact.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đổi từ size M sang L hết hàng: order cũ/giá/QR vẫn intact
- **Đối chiếu regression:** T03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Rollback on invalid unit, no phantom inventory.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-17` — Reschedule/cancel contract

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T12

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đổi lịch/hủy có thể ảnh hưởng quyền thuê đã confirmed, phí, hoàn tiền và chính sách shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/booking/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Rental booking change window and policy snapshots.
2. Validate cancellation window, compute snapshot fee, atomic reschedule allocations, refund obligations and outbox.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T12: lịch mới không đủ QR → lịch cũ không release; không thu/hủy phí hai lần.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T12: lịch mới không đủ QR → lịch cũ không release; không thu/hủy phí hai lần
- **Đối chiếu regression:** T12 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Failed reschedule preserves prior booking.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-18` — Group rentals and shared return_due

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T07

**1) Bối cảnh và mục tiêu nghiệp vụ**

Thuê nhóm có nhiều size/QR trong 1 order và chung return_due, được trả nhiều đợt.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/booking/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Multi-variant qty, multiple QR allocations one order.
2. Group lines/participants basic metadata, qty allocations exact, shared deadline and partial-returns future; skip advanced per-person settlement.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- 10 QR thuộc order đều có same due; trả 8 chiếc không tự đóng cả đơn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** 10 QR thuộc order đều có same due; trả 8 chiếc không tự đóng cả đơn
- **Đối chiếu regression:** T07 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Every unit uniquely assigned and common time.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-19` — Booking waitlist event contract

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** BKG-08

**1) Bối cảnh và mục tiêu nghiệp vụ**

Waitlist chỉ nhận thông báo khi có đồ, không tự hứa giữ hàng khi người khác vừa trả.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__booking_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/booking/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Emit availability event only; no auto-hold.
2. Emit availability/holdExpired/unitReady event contract with shop/variant/date and dedupe key; no direct reserve.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Gửi thông báo rồi khách chưa mở vẫn không có hold; event retry không gửi trùng vô hạn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Gửi thông báo rồi khách chưa mở vẫn không có hold; event retry không gửi trùng vô hạn
- **Đối chiếu regression:** BKG-08 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Waitlist never owns rental unit.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-20` — Booking API/error docs

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Booking errors là nội dung FE phải hiển thị: hết hàng, hold expired, quyền không đủ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/booking/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/booking/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/booking/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** OpenAPI, 409 code, traceable Idempotency-Key for mutations.
2. Document OpenAPI sample quote/hold/confirm/amend/cancel, 409 codes conflict, validation, webhook-independent flow.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- FE đọc spec phân biệt `UNIT_SLOT_CONFLICT`, `HOLD_EXPIRED`, `PAYMENT_NOT_VERIFIED`.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** FE đọc spec phân biệt `UNIT_SLOT_CONFLICT`, `HOLD_EXPIRED`, `PAYMENT_NOT_VERIFIED`

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Collection covers create/hold/confirm/amend.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B08-21` — Stress & tenant integration suite

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `booking` · **Phụ thuộc:** `B07-10` · **Test IDs:** T01;T02;T03;T04;T12

**1) Bối cảnh và mục tiêu nghiệp vụ**

Phải kiểm chứng booking như giao dịch thật, không chỉ gọi endpoint tuần tự.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/booking/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B08-21.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** T01 T02 T03 T04 T12 with Testcontainers concurrency barrier.
2. Run T01–T04/T12 with 2 shop, 10+ parallel requests, conflict inspection and cleanup, publish runnable collection.
3. **Quy tắc phase (khi liên quan):** Không hai effective allocation cho cùng QR overlap; pending review không tự hold; reallocation/reschedule atomic.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không trùng allocation HELD/CONFIRMED; không orphan, không sai số tồn trên DB.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không trùng allocation HELD/CONFIRMED; không orphan, không sai số tồn trên DB
- **Đối chiếu regression:** T01, T02, T03, T04, T12 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No double booking under DB tests.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C1–C5, EC1.1, BKG-01..08; ERD Booking; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b09"></a>
## B09 — Rental Operations, fitting và fulfilment

**Stage:** BACKEND · **Mục tiêu:** Handover/ReturnBatch/Inspection/Readiness/Fitting/Delivery; QC quyết định ready · **Phase trước:** B08.

### A. Luồng nghiệp vụ / phạm vi

Sau giao đồ, khách có thể trả 8/10 chiếc, 2 chiếc còn lại chưa trả. Mỗi QR trả về cần kiểm tra riêng; nếu cần giặt, sửa hoặc hỏng, nó chưa sẵn sàng cho đơn mới.

Hỏng bất ngờ dù đụng lịch đã CONFIRMED vẫn được ghi nhận **sự cố + cảnh báo conflict**, không tự hủy hợp đồng khách khác. Ready sớm chỉ khi QC đạt và không xâm phạm quyền thuê ban đầu.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** return_batches; return_batch_items; alteration_requests; fitting_appointments; delivery_tasks; operational_conflicts.
- **Bất biến bắt buộc:** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
- **Điều kiện kết thúc phase:** T05–T07, T13 pass; giao nhận QR và physical readiness audit đầy đủ

### Phối hợp BE ↔ FE theo vertical slice

Sau `B09-04/09/13/15` xây `F02-10..13`, `F03-11`; test fitting no-show tách QR, QC buffer, delivery failure và QR replacement.

### C. Hướng dẫn từng task

### `B09-01` — Handover model và quyền

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Giao đồ là thời điểm chuyển trách nhiệm vật lý cho khách, phải biết ai giao, lúc nào, qua hình thức nào.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `operations/internal/{web,application,domain,infrastructure}/` | Return batches, inspection, readiness, fitting and delivery workflows. |
| `backend/src/test/java/com/dipxinh/operations/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Handover to customer by QR, staff actor, actual pickup at.
2. Model handover per order, actor, proof/media, pickup method IN_STORE/LOCAL_DELIVERY and event time, role control.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không giao hai lần cùng QR; đơn chưa confirmed không tự chuyển thành đang thuê.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không giao hai lần cùng QR; đơn chưa confirmed không tự chuyển thành đang thuê

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không handover unit không thuộc confirmed order.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-02` — Handover scan API

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên quét QR lúc khách nhận để bảo đảm giao đúng món đã phân bổ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/operations/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Staff scan QR list của trang phục chính + tick xác nhận checklist phụ kiện đi kèm (`included_accessories` — 7A) + signature/evidence metadata.
2. POST handover scans, compare allocation of order, kiểm tra đã thu đủ rental balance + deposit, lưu trạng thái checklist phụ kiện đi kèm (không đòi QR riêng cho phụ kiện mặc định), validate not yet handed over, attach note/proof, audit.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Scan QR khác đơn trả 409; scan lặp không tạo hai bản giao; trạng thái cập nhật đúng.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Scan QR khác đơn trả 409; scan lặp không tạo hai bản giao; trạng thái cập nhật đúng

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Duplicate handover rejected/idempotent.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-03` — ReturnBatch model

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T07

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một đơn nhóm có thể trả 8/10 rồi trả 2/10; mỗi lần trả là ReturnBatch riêng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/operations/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Return batch many QR partial return against original order.
2. Model return_batches and return_batch_items with allocation refs, receivedAt, staff, method, inspection pending.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Mỗi allocation chỉ ghi nhận trả cuối cùng một lần; order chưa đóng khi còn QR chưa trả.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Mỗi allocation chỉ ghi nhận trả cuối cùng một lần; order chưa đóng khi còn QR chưa trả
- **Đối chiếu regression:** T07 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Original return_due stays, no duplicate returns.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-04` — Return scan API

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T07

**1) Bối cảnh và mục tiêu nghiệp vụ**

Quét QR lúc trả cần tìm allocation đang giao và tránh trả nhầm món/đúp.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/operations/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Validate unit belongs allocation, available state.
2. API scan-to-return with order/shop check and batch selection, duplicate guard, proof and actual time.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T07 trả 8 rồi 2 thành hai batch; thử trả lại QR cũ báo đã nhận.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T07 trả 8 rồi 2 thành hai batch; thử trả lại QR cũ báo đã nhận
- **Đối chiếu regression:** T07 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T07 8/10 rồi thêm 2 thành công.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-05` — Return inspection per unit

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Trả đồ không đồng nghĩa đã sẵn sàng cho thuê tiếp: phải kiểm tra tình trạng từng chiếc.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/operations/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** PASS/CLEANING/DAMAGE/MISSING_ACCESSORY/LATE plus checklist phụ kiện đi kèm (`included_accessories` — 7A), evidence, remarks.
2. Inspection per QR + đối chiếu checklist phụ kiện lúc giao: CLEAN/CLEANING_NEEDED/DAMAGED/MISSING_ACCESSORY, evidence, đề xuất phí sự cố hoặc tính phí trả trễ sau `late_return_grace_minutes` (4A), staff signature.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Nhận 10 QR nhưng 2 DAMAGED: hai QR bị chặn availability, không ảnh hưởng tám QR còn lại.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Nhận 10 QR nhưng 2 DAMAGED: hai QR bị chặn availability, không ảnh hưởng tám QR còn lại

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 1 unit có current inspection state and audit.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-06` — Create buffer/unavailability

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Giặt, chỉnh sửa và bảo trì sinh khoảng không khả dụng sau khi khách trả.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/operations/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Cleaning, alteration, maintenance blocks with expectedReadyAt.
2. Create unavailability with reason and expected_ready_at, guard overlaps with active allocations via conflict alerts not denial.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Việc giặt bị trễ làm lịch tương lai có rủi ro, system ghi conflict chứ không tự xóa booking.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Việc giặt bị trễ làm lịch tương lai có rủi ro, system ghi conflict chứ không tự xóa booking
- **Đối chiếu regression:** T05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Unready unit blocked booking.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-07` — ActualReadyAt quality gate

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đồ giặt xong sớm có thể mở lại lịch nhưng chỉ khi QC xác nhận, và không xâm phạm thời hạn thuê cũ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/operations/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B09-07.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Only staff inspection PASS can early-release future buffer.
2. Require inspector + passed quality check then actual_ready_at; shorten unavailability after contract end, recalc availability.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T05: không cho người khác đặt trước kết thúc quyền thuê khách trước dù actual ready sớm.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T05: không cho người khác đặt trước kết thúc quyền thuê khách trước dù actual ready sớm
- **Đối chiếu regression:** T05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không phá rental contractual window.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-08` — Unexpected damage/late conflict

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T06

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đồ hỏng/tới muộn có thể đụng booking đã CONFIRMED trong tương lai, nghiệp vụ không thể giả vờ không tồn tại.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/operations/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Block physical unit even if confirmed future allocation exists.
2. Persist damage/late unit_unavailability even overlapping confirmed, search impacted orders, create operational_conflicts + alert.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T06: báo hỏng thành công và booking khách sau vẫn confirmed/pending resolution, không auto cancel.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T06: báo hỏng thành công và booking khách sau vẫn confirmed/pending resolution, không auto cancel
- **Đối chiếu regression:** T06 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Issue created + operational conflict, not auto cancel.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-09` — Conflict admin triage

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T06

**1) Bối cảnh và mục tiêu nghiệp vụ**

Manager cần xử lý conflict phát sinh bằng đổi QR, đổi ngày hoặc hủy theo chính sách.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/operations/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop, user, variant/size, pickup_at, return_due_at, policy và lựa chọn QR (nếu staff).
- **Output:** RentalOrder/Hold/Allocation đúng transaction, valid_until, price snapshot và conflict code.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** List affected bookings, reasons, manual reassign/reschedule/cancel.
2. Expose conflict queue, severity, impacted order, action/reason/permission and transactional reassignment links.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Thay QR thất bại không ghi conflict RESOLVED; lịch sử ai xử lý và lý do vẫn xem được.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Thay QR thất bại không ghi conflict RESOLVED; lịch sử ai xử lý và lý do vẫn xem được
- **Đối chiếu regression:** T06 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Workflow có audit và atomic reallocation.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-10` — Alteration requests and restore

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Chỉnh sửa số đo làm món bị chặn trong khoảng thao tác; có thể hoàn nguyên cần kiểm tra lại.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/operations/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Basic measurements, lùi `block_start_at = pickup_at - pre_pickup_buffer` trên `rental_allocations` khi có sửa đồ trước giao (8A), và giữ `unit_unavailability(ALTERATION)` khi `needs_restoration = true` sau trả.
2. Alteration request with measurements before/after, deadlines, staff/manager approval (`O8A`), cập nhật `block_start_at` atomic (GiST check), restore state + QC `ActualReadyAt` và evidence.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đồ đang chỉnh sửa không được xuất làm available; cancel alteration không bỏ qua QC.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đồ đang chỉnh sửa không được xuất làm available; cancel alteration không bỏ qua QC

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Alteration status changes availability.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-11` — FittingPolicy capacity

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Lịch thử theo số nhân viên/phòng/sức chứa shop, không giữ QR đồ thuê.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/operations/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Set slots duration (mặc định 30 phút theo `O1A`, migration `V10+` sửa default `slot_minutes` từ 60 về 30 — 8A), shop capacity, holiday exceptions.
2. Store fitting_policy capacity, slot length (30/45/60 phút)/operating hours, per-shop bookable windows, prevent invalid intervals.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Lịch thử đầy không cho thêm appointment; không sinh RentalAllocation khi tạo fitting.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Lịch thử đầy không cho thêm appointment; không sinh RentalAllocation khi tạo fitting

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Capacity by shop/date; no QR held.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-12` — Fitting appointment concurrency

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T13

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hai khách đặt khung thử cuối cùng cùng lúc có thể vượt capacity nếu chỉ COUNT rồi INSERT.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/operations/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B09-12.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Transaction seats lock/capacity check.
2. Lock slot/capacity row or serializable transaction, count confirmed fitting, retry/409 when full.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T13: capacity=2 ba request đồng thời thì tối đa hai confirmed.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T13: capacity=2 ba request đồng thời thì tối đa hai confirmed
- **Đối chiếu regression:** T13 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Capacity=2 with 3 concurrent => at most 2 confirmed.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-13` — Fitting create/change/cancel API

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách đặt, đổi, hủy lịch thử; shop nhìn danh sách cần chuẩn bị nhưng không bị trừ QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__operations_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/operations/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer/staff appointment workflow (cho phép khách đặt nhanh bằng Tên + SĐT trên Storefront không bắt buộc login `AppUser`, có rate-limit chống spam — 6A) và notification events.
2. API list available slots, create/reschedule/cancel liên kết `customer_profiles` (`user_id` nullable), validation, no-show 15 phút giải phóng ghế thử (`O2A`), notification and policy close window.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Reschedule sang giờ full thất bại thì giữ giờ cũ; cancel giải phóng sức chứa một lần.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Reschedule sang giờ full thất bại thì giữ giờ cũ; cancel giải phóng sức chứa một lần

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** User sees correct slot, cancellations free seat.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-14` — DeliveryTask outbound/inbound

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhận và trả có thể chọn hình thức độc lập: giao nội thành chiều đi, nhận tại shop chiều về, hoặc ngược lại.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `operations/internal/{web,application,domain,infrastructure}/` | Return batches, inspection, readiness, fitting and delivery workflows. |
| `backend/src/test/java/com/dipxinh/operations/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Pickup vs return delivery method independent, local only.
2. DeliveryTask direction OUTBOUND/RETURN, address/contact snapshot, staff assignment, times/status; no inter-province automation.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không suy ra returnMethod từ pickupMethod; tạo task thiếu địa chỉ khi giao tận nơi bị reject.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không suy ra returnMethod từ pickupMethod; tạo task thiếu địa chỉ khi giao tận nơi bị reject

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Two directions separate status and charges.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-15` — Manual delivery milestones

**Ưu tiên:** P1 · **Ước lượng gốc:** 3h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Trong pilot không tích hợp đơn vị vận chuyển tự động; nhân viên tự cập nhật các mốc.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `operations/internal/{web,application,domain,infrastructure}/` | Return batches, inspection, readiness, fitting and delivery workflows. |
| `backend/src/test/java/com/dipxinh/operations/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Staff set status, courier notes and arrival timestamps.
2. Define assigned→en_route→delivered/failed statuses, actor and timestamps, proof of handover and retry rules.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff không thể đánh DELIVERED khi chưa assigned theo policy; milestone lặp không nhân đôi đơn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff không thể đánh DELIVERED khi chưa assigned theo policy; milestone lặp không nhân đôi đơn

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Only authorized staff can complete delivery.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-16` — Returns and readiness jobs

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Công việc quá hạn, chưa QC và ready-late phải có job nhắc; job không được thay kết luận thực tế.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__operations_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/operations/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Overdue reminders, cleaning readiness after inspection.
2. Periodic scan overdue returns/pending inspections/expectedReady passed; emit notifications/operational conflicts idempotently.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Job chạy lại không sinh alert trùng liên tục và không set actual_ready_at tự động.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Job chạy lại không sinh alert trùng liên tục và không set actual_ready_at tự động

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Worker idempotent, not auto-release on expected ready alone.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-17` — Operational audit + read model

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop cần truy dấu vì sao một QR hiện không sẵn sàng và nhân viên nào thay đổi.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/operations/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/operations/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/operations/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Calendar of unit occupancy and maintenance/conflicts.
2. History timeline unit/return/conflict/alteration/delivery, read model shop-scoped, auditable transitions.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Manager xem timeline xác định QR đã trả nhưng đang giặt; staff ngoài shop không đọc được.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Manager xem timeline xác định QR đã trả nhưng đang giặt; staff ngoài shop không đọc được

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Reports distinguish contractual vs physical unavailable.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B09-18` — Integration suite T05–T07 T13

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `B08-21` · **Test IDs:** T05;T06;T07;T13

**1) Bối cảnh và mục tiêu nghiệp vụ**

Các case vật lý là bằng chứng quy trình thuê đủ an toàn trước finance.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/operations/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B09-18.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Verify early readiness, late break, partial returns and capacity.
2. Run T05–T07/T13: release early rights, damage overlap, partial returns, fitting concurrency on DB test.
3. **Quy tắc phase (khi liên quan):** Không release unit trước quyền thuê còn hiệu lực; damaged/lost block được lưu cả khi xung đột booking tương lai; manual intervention.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Mỗi kịch bản có setup/action/assert DB status and no booking auto-cancel.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Mỗi kịch bản có setup/action/assert DB status and no booking auto-cancel
- **Đối chiếu regression:** T05, T06, T07, T13 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** All targeted tests pass.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint B4, D1/D2, C5, EC2; OPS-01..04; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b10"></a>
## B10 — Finance, payment verification và ký quỹ

**Stage:** BACKEND · **Mục tiêu:** Obligation/Transaction/DepositLedger/Refund; không double apply, không over-refund · **Phase trước:** B09.

### A. Luồng nghiệp vụ / phạm vi

Khách có thể đặt trước 300k, thuê còn 700k, ký quỹ 1 triệu, và có phí hỏng được shop xác nhận sau khi trả. Các khoản này không phải một biến balance chung.

Đối soát thủ công: ảnh chuyển tiền ≠ tiền đã xác minh. Refund pending **giữ trước** số dư khả hoàn; VERIFIED_REFUNDED mới ghi tiền đã trả. Phí đề xuất chưa phải nợ; mỗi phí không được vừa thu tiền mặt vừa khấu trừ ký quỹ vượt mức.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** payment_obligations; payment_transactions(idempotency_key,status,amount); rental_incidents(proposed_fee,final_fee); deposit_accounts; deposit_movements; deposit_refund_requests.
- **Bất biến bắt buộc:** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
- **Điều kiện kết thúc phase:** T08–T11 pass, fully audited deposit ledger và settlement

### Phối hợp BE ↔ FE theo vertical slice

Sau `B10-15/11` tích hợp `F02-14/15`; phân biệt collected vs verified, proposed vs finalized, refund pending vs executed.

### C. Hướng dẫn từng task

### `B10-01` — Payment obligations separated

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T08

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách có nhiều nghĩa vụ riêng: tiền đặt trước, tiền thuê còn lại, ký quỹ, phí phát sinh; không gộp một số balance.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Define advance/rental balance/deposit/incident charge distinct.
2. Model payment_obligations kind/amount_due/status, order snapshot and line allocation, guard negative/duplicate obligations.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một khoản deposit được phân biệt với revenue thuê; phí đề xuất không tự tạo obligation phải trả.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một khoản deposit được phân biệt với revenue thuê; phí đề xuất không tự tạo obligation phải trả
- **Đối chiếu regression:** T08 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Proposed incident not inserted as due.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-02` — Payment transaction model

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ghi nhận lệnh thu/hoàn gồm cash/bank, pending/verified/failure, reference không phải bằng chứng cuối cùng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** PENDING/VERIFIED/FAILED manual cash/bank, idempotency key.
2. payment_transactions with kind/method/amount/status/idempotency/reference, actor and verifiedAt, link obligation.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một bank screenshot không tự VERIFIED; retry callback/manual submit không sinh hai transaction verified.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một bank screenshot không tự VERIFIED; retry callback/manual submit không sinh hai transaction verified

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No duplicate verification under retries.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-03` — Manual payment verification

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop chỉ tính đã thu khi nhân viên đã đối soát tiền thực vào tài khoản/tiền mặt.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Staff initiates, authorized verifies only after bank reconciliation.
2. API record pending then manager/staff permission verify, reconcile bank transaction/reference, immutable verified event.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Người upload ảnh chuyển tiền không thể tự xác minh; verified action lặp không cộng nợ hai lần.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Người upload ảnh chuyển tiền không thể tự xác minh; verified action lặp không cộng nợ hai lần

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Screenshot alone cannot mark VERIFIED.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-04` — Split/multiple payments

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách có thể trả tiền theo nhiều lần, một obligation còn dư tới khi đủ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Advance, balance, remaining; outstanding totals computed from ledger.
2. Apply verified payments to obligations with allocation amounts, partial paid, outstanding snapshot, no overpay without policy.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hai lần thu 30%/70% thành PAID; không thể áp dụng tổng 120% bằng race.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai lần thu 30%/70% thành PAID; không thể áp dụng tổng 120% bằng race

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Partial pay does not mark all paid.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-05` — DepositAccount balance rules

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T09

**1) Bối cảnh và mục tiêu nghiệp vụ**

Số dư ký quỹ phải là tiền thực thu đã xác minh trừ những khoản đã khấu trừ, đã hoàn và tiền hoàn đang giữ chỗ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Source of truth `deposit_movements` signed ledger + trừ `open_incident_exposure` khỏi số dư khả hoàn (5A).
2. DepositAccount lock/read derived balance: `refundable = verified_deposits - applied_charges - verified_refunds - pending_refund_requests - open_incident_exposure` (với `open_incident_exposure = SUM(COALESCE(final_fee, proposed_fee))` của mọi sự cố đang `REPORTED`/`PENDING_SETTLEMENT`/`DISPUTED`); no mutable balance as truth.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Với deposit 1 triệu, apply 200k, reserve refund 500k: chỉ còn 300k khả hoàn cho request mới.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Với deposit 1 triệu, apply 200k, reserve refund 500k: chỉ còn 300k khả hoàn cho request mới
- **Đối chiếu regression:** T09 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Refundable = verified deposits − applied charges − paid refunds − pending reserved − open incident exposure.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-06` — Deposit movements immutable

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Sổ quỹ ký quỹ chỉ thêm bản ghi COLLECT/REFUND/APPLY_CHARGE/CORRECTION, không sửa bản cũ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Deposit collect/charge apply/refund/adjust with references.
2. Append-only deposit_movements with signed amount/idempotency/reference/actor, transaction lock and audit correction reason.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một payment verify lại không tạo hai COLLECT; ledger không được UPDATE/DELETE business history.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một payment verify lại không tạo hai COLLECT; ledger không được UPDATE/DELETE business history

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No UPDATE/DELETE money ledger in normal flow.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-07` — DepositRefundRequest lifecycle

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T10

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hoàn ký quỹ có quy trình yêu cầu→duyệt→đang xử lý→đã chuyển thật, không nhảy ngay tới hoàn thành.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** REQUESTED/APPROVED/PROCESSING/PAID/FAILED/CANCELLED with reservations.
2. Model refund_request statuses PENDING/APPROVED/PROCESSING/VERIFIED_REFUNDED/REJECTED/CANCELLED, amount reservation per account.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Request pending phải giảm available refundable; rejected giải phóng reservation đúng một lần.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Request pending phải giảm available refundable; rejected giải phóng reservation đúng một lần
- **Đối chiếu regression:** T10 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Pending locks funds, no money sent until verified.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-08` — Early partial refund permissions

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T09

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mặc định chỉ hoàn khi đã trả đủ, kiểm tra và đối soát; ngoại lệ hoàn sớm một phần cần người có quyền và lý do.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Owner-approved permission and reason, safe balance checks.
2. Guard full return/inspection/fees resolved; `earlyPartial` capability/reason and optionally 2-person approval ADR.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff thiếu quyền không hoàn sớm; unpaid/proposed incident không tự được khấu trừ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff thiếu quyền không hoàn sớm; unpaid/proposed incident không tự được khấu trừ
- **Đối chiếu regression:** T09 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Staff without approval gets 403.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-09` — Concurrent refunds same account

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T09

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hai nhân viên cùng bấm hoàn có thể thanh toán vượt tiền ký quỹ nếu chỉ kiểm tra trước lock.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `finance/internal/application/RefundDepositUseCase.java` | Lock deposit account; refundable = verified collected − applied charges − paid refunds − pending reserved − open incident exposure (5A); kiểm quyền/lý do. |
| `finance/internal/domain/DepositMovement.java` | Ledger append-only với idempotency key và payment reference; chỉ verified transfer tạo REFUND movement. |
| `backend/src/test/java/com/dipxinh/finance/ConcurrentDepositRefundIT.java` | Hai nhân viên hoàn cùng lúc; tổng verified + reserved không bao giờ vượt số dư. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** SELECT FOR UPDATE/advisory txn safe balance, idempotency.
2. SELECT FOR UPDATE deposit_account; calculate remaining minus reservations and commit request atomically; unique idempotency.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T09: tổng requests reserved + verified <= balance; request còn lại trả 409 rõ ràng.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T09: tổng requests reserved + verified <= balance; request còn lại trả 409 rõ ràng
- **Đối chiếu regression:** T09 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Two simultaneous refunds never over-refund.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-10` — Verify external/manual refund transfer

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T10

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tạo yêu cầu trả tiền không có nghĩa ngân hàng đã chuyển thành công; cần bước xác minh thủ công.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Distinguish PENDING and PAID; append movement after proof of transfer verified.
2. Capture external transfer evidence and verifier, create VERIFIED payment/refund movement once only after actual paid, state transition protected.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T10: PROCESSING không giảm verified money; verify cùng reference 2 lần chỉ ghi một movement.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T10: PROCESSING không giảm verified money; verify cùng reference 2 lần chỉ ghi một movement
- **Đối chiếu regression:** T10 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T10 idempotency and ledger exact once.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-11` — Incident proposed/final lifecycle

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T08

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên có thể đề xuất phí hỏng, nhưng nghĩa vụ bồi thường chỉ có khi đã thỏa thuận/duyệt final_fee.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `finance/internal/{web,application,domain,infrastructure}/` | Payment obligation/verification, deposit account/ledger, refunds và audit. |
| `backend/src/test/java/com/dipxinh/finance/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Staff proposes; Manager/Owner finalizes fee; khách phản đối chuyển sang `DISPUTED` (bổ sung ở migration `V10+`) và được chốt cuối bởi Owner/Manager sau thương lượng (`SETTLED`/`WAIVED` — 5A); proposed/disputed chưa phải nghĩa vụ tự khấu trừ nhưng được tính vào `open_incident_exposure`.
2. Incident type DAMAGE/LOST/LATE/MISSING_ACCESSORY etc, evidence, proposed_fee, final_fee, status (`REPORTED`/`DISPUTED`/`PENDING_SETTLEMENT`/`SETTLED`/`WAIVED`), resolver; no AI automated dispute.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T08: đề xuất 300k nhưng final 150k thì obligation chỉ 150k; phí proposed không khấu trừ được.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T08: đề xuất 300k nhưng final 150k thì obligation chỉ 150k; phí proposed không khấu trừ được
- **Đối chiếu regression:** T08 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 300k proposed to 150k final → due only 150k.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-12` — Apply final incident from deposit

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T11

**1) Bối cảnh và mục tiêu nghiệp vụ**

Finalized charge có thể khấu trừ ký quỹ thay vì thu thêm cash nhưng chỉ phần obligation chưa thanh toán.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `finance/internal/{web,application,domain,infrastructure}/` | Payment obligation/verification, deposit account/ledger, refunds và audit. |
| `backend/src/test/java/com/dipxinh/finance/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Charge one-time application limited by unpaid due.
2. Lock charge obligation+deposit account, apply amount <= outstanding, append APPLY_CHARGE, update allocations and audit.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Khấu trừ 200k x2 bằng retry chỉ trừ một lần; không apply từ pending incident.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Khấu trừ 200k x2 bằng retry chỉ trừ một lần; không apply từ pending incident
- **Đối chiếu regression:** T11 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Cannot deduct same fee more than amount outstanding.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-13` — Cash pay + deposit applied race

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T11

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một khoản phí có thể được staff ghi thu tiền mặt đồng lúc staff khác khấu trừ ký quỹ, gây thu trùng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `finance/internal/{web,application,domain,infrastructure}/` | Payment obligation/verification, deposit account/ledger, refunds và audit. |
| `backend/src/test/java/com/dipxinh/finance/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Serialize final charge balance under concurrent settlements.
2. Serialize obligation settlement and deposit application; enforce sum(verified cash + deposit applied) <= obligation due.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T11: thu cash và trừ ký quỹ cạnh tranh không vượt final charge; không double settlement.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T11: thu cash và trừ ký quỹ cạnh tranh không vượt final charge; không double settlement
- **Đối chiếu regression:** T11 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No combined amount exceeds remaining due.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-14` — Cancellation/refund policy application

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hủy/đổi hợp đồng có thể cần hoàn tiền đã thu và xử lý deposit theo policy snapshot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Apply policy snapshot, generate adjusted obligations and audit.
2. Price/cancel fee calculator on original contract, create net obligations/refund requests, no silent delete payments, lock state.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hủy đơn đã nhận tiền: ghi adjustment/refund chứ không sửa dòng VERIFIED cũ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hủy đơn đã nhận tiền: ghi adjustment/refund chứ không sửa dòng VERIFIED cũ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Cancel due + refund consistent with agreed snapshot.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-15` — Finance API by roles

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner/Manager/Staff nhìn chức năng tài chính khác nhau; API phải cưỡng chế phân quyền thật.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/finance/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** GET obligations/payment ledger/refunds, POST verify and settle.
2. Endpoints obligations/payments/incidents/refunds/settlement with shop scope, capability checks, amount validation, audit.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff không thể bypass UI gọi refund approve; customer chỉ đọc thanh toán của đơn họ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff không thể bypass UI gọi refund approve; customer chỉ đọc thanh toán của đơn họ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No tenant crossing; staff cannot overstep refund rights.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-16` — Daily reconciliation view

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Cuối ngày chủ shop cần biết số tiền đã thu, chưa thu, đang hoàn và phí bồi thường final.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/finance/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/finance/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/finance/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Show pending cash/bank transfer, confirmed receipts, pending refunds.
2. Reporting by shop/date/payment method, separate pending/verified/deposit liability/revenue, export CSV if planned.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Tổng report đối chiếu được với movements; pending không bị cộng vào tiền đã nhận.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Tổng report đối chiếu được với movements; pending không bị cộng vào tiền đã nhận

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Finance ledger and actual transfer marked distinctly.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-17` — Audit/idempotency and DB constraints

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Bất biến tài chính đòi audit và khóa ràng buộc DB ở nơi phù hợp, không chỉ comment service.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/finance/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Unique idempotency keys per operation scope, external ref.
2. Review unique idempotency, FK, nonnegative amount checks, immutability policy, transactional boundaries and actor logs.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Tạo verified refund trùng key thất bại; audit giải thích được ai approved và verified.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Tạo verified refund trùng key thất bại; audit giải thích được ai approved và verified

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Retried request gets same outcome.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B10-18` — Finance test suite T08–T11

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `finance` · **Phụ thuộc:** `B09-18` · **Test IDs:** T08;T09;T10;T11

**1) Bối cảnh và mục tiêu nghiệp vụ**

Trước khi đưa UI cho staff, phải chứng minh không over-refund/khấu trừ trùng trong đồng thời.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/finance/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B10-18.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Edge cases pending vs paid/charge; multi tenant.
2. Test T08–T11 with proposed vs final, concurrent refund/charge, pending vs verified and ledger reconciliation.
3. **Quy tắc phase (khi liên quan):** Proposed incident fee chưa phải nghĩa vụ; refund pending reserve; chỉ transfer VERIFIED mới ghi refund movement; không double charge.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Sau mỗi case verify movement totals, reserved amounts, obligations; không chỉ assert HTTP 200.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Sau mỗi case verify movement totals, reserved amounts, obligations; không chỉ assert HTTP 200
- **Đối chiếu regression:** T08, T09, T10, T11 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** All tests pass under real PostgreSQL concurrency.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint E2/E4, EC3, PAY-01..06; ERD Finance; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b11"></a>
## B11 — Sales cart, online checkout và SaleOrder (mở rộng mới)

**Stage:** BACKEND · **Mục tiêu:** Cart/SaleOrder/StockReservation; bán không âm tồn, checkout idempotent · **Phase trước:** B10.

### A. Luồng nghiệp vụ / phạm vi

Theo phạm vi V1 mới, khách chọn hàng bán, thêm vào cart, nhập thông tin nhận hàng, checkout, shop xác minh chuyển khoản rồi đóng gói/giao. Đây là **SaleOrder độc lập RentalOrder**.

Cart không tự giữ stock; thao tác checkout mới dự kiến giữ tồn theo TTL chốt ở B00. Quy tắc trừ stock phải được ghi rõ trước code; test 2 khách tranh món cuối, cancel/expire/verify cùng lúc và trả hàng/hoàn tiền.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** sale_carts and items; sale_orders and items; sale_stock_reservations; sale payments / fulfilments / returns / refunds — THIẾT KẾ THÊM, không có đủ trong starter SQL v1.1.
- **Bất biến bắt buộc:** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
- **Điều kiện kết thúc phase:** S01–S10 pass; cart → sale order → stock reserve → settle → fulfill/cancel/return

### Phối hợp BE ↔ FE theo vertical slice

Sau `B11-04/09/14/15/16` tích hợp `F03-07..10`, `F02-16` ngay; kiểm QR inventory khác sale stock, hold 30 phút, paid late, partial return.

### C. Hướng dẫn từng task

### `B11-01` — Sale domain ADR/ERD finalized

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Module Sale là bổ sung so với baseline, phải chốt workflow trước SQL và tránh reuse RentalOrder sai nghiệp vụ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/sales/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Detail `sale_orders` gắn `customer_profiles(shop_id, id)` (`user_id` nullable để hỗ trợ cả Storefront login và Walk-in/POS tại quầy — 6A), lines, cart, reservations 2 chặng (`AWAITING_TRANSFER` 30p → `AWAITING_VERIFICATION` theo giờ shop — 1A), payment/refund and statuses.
2. ADR cart→checkout→reserved (2-stage TTL)→payment verified→packed→delivered/completed→cancelled/returned/refunded + `Replacement SaleOrder` cho đổi size giữ giá snapshot (`6A`), roles/policy.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Mỗi transition có điều kiện, inventory effect và permission; gateway chưa được giả định đã tích hợp.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Mỗi transition có điều kiện, inventory effect và permission; gateway chưa được giả định đã tích hợp
- **Đối chiếu regression:** S03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Approved schema separate rental vs sale, composite FKs.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-02` — Flyway migrations SaleOrder

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Schema Sales cần hỗ trợ tồn bán, reserved, order/payment/return độc lập, tenant-safe.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/sales/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Create `sale_orders` (FK sang `customer_profiles(shop_id,id)` và `replacement_for_return_id` nullable) and items, `stock_reservations` (có `hold_stage`), indexes, snapshots.
2. Flyway `sale_carts`, `sale_orders`, `sale_order_items`, `sale_stock_reservations`, `sale_return_requests`/`items`/`refunds`, unique idempotency, composite FK, check status/qty.
3. Viết migration/kiểm chứng cấu trúc hoặc architecture test đúng phạm vi task; chạy với DB/CI sạch và xác minh việc nâng cấp không phá quan hệ dữ liệu hiện có.
4. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
5. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Flyway clean DB tạo bảng sales; thử FK shop chéo bị DB reject, no duplicate stock movement.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Flyway clean DB tạo bảng sales; thử FK shop chéo bị DB reject, no duplicate stock movement
- **Đối chiếu regression:** S01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Empty DB migrate safely and downgrade safety documented.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-03` — Shopping cart guest/account policy

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S06

**1) Bối cảnh và mục tiêu nghiệp vụ**

Giỏ hàng chỉ là danh sách ý định mua, không mặc nhiên giữ kho; guest cart có nguy cơ trộn shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/sales/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Guest/account cart trên Storefront (yêu cầu đăng nhập `AppUser` lúc khách tự bấm checkout online, trong khi Staff tạo đơn Walk-in tại quầy qua `customer_profiles` không cần cart/account — 6A), merge on login, limit quantity, tenant slug scope.
2. Chốt guest cart token/session, merge on login, cart TTL, one-shop-per-cart policy, max qty and stale price behavior.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Customer mở cart shop A rồi sang B không checkout lẫn items; bỏ cart không khóa stock.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Customer mở cart shop A rồi sang B không checkout lẫn items; bỏ cart không khóa stock
- **Đối chiếu regression:** S06 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Cart cannot mix items from 2 shops.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-04` — Cart API

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Cart API hỗ trợ add/change/remove/read; khách sửa quantity không được làm hỏng tồn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `sales/internal/application/CheckoutUseCase.java` | Server reprice cart, atomically reserve stock, tạo SaleOrder và idempotency record. |
| `sales/internal/web/SaleCheckoutController.java` | POST /v1/shops/{shopSlug}/sales/checkout với idempotency key; 201/409 cụ thể. |
| `backend/src/test/java/com/dipxinh/sales/ConcurrentCheckoutIT.java` | Hai người checkout số hàng cuối cùng; chỉ bên đủ stock thành công. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Add/update/remove/list cart items, rerun sale price/availability.
2. CRUD cart items with validation shop/variant ACTIVE+supportsSale, qty caps, upsert uniqueness and auth/guest ownership.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Sửa quantity 0 thì remove theo policy; qty âm bị 400; không đọc cart token người khác.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Sửa quantity 0 thì remove theo policy; qty âm bị 400; không đọc cart token người khác

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Invalid qty and archived product rejected.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-05` — Checkout request validation

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Checkout nhận thông tin giao/nhận, liên hệ, địa chỉ và lựa chọn payment nhưng không nhận giá từ client.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `sales/internal/{web,application,domain,infrastructure}/` | Cart/SaleOrder/StockReservation/Returns; state machines riêng rental. |
| `backend/src/test/java/com/dipxinh/sales/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer info, address/contact, pickup/delivery option pilot.
2. Validate cart lines, delivery mode, recipient, address when needed, stock, shop active, idempotency and format.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Checkout thiếu địa chỉ ship bị reject; sửa productId shop khác/negative qty không sinh order.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Checkout thiếu địa chỉ ship bị reject; sửa productId shop khác/negative qty không sinh order

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** API sanitizes PII and returns validation errors.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-06` — Sale quote backend-side

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tổng tiền mua do server tính từ giá snapshot, discount/shipping/tax policy; client chỉ gửi selection.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/sales/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Reprice based on current policy; create frozen line amount.
2. Compute line totals BigDecimal, discount precedence, shipment fee if configured, payment amount; recompute at commit.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S10: sửa giá JS/JSON không đổi total; stale quote trả price_changed decision hoặc recomputed confirmation.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S10: sửa giá JS/JSON không đổi total; stale quote trả price_changed decision hoặc recomputed confirmation
- **Đối chiếu regression:** S03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Client-forged unit price ignored.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-07` — Stock reservation transaction

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi hai checkout giành tồn cuối phải khóa hàng trước khi tạo thành nghĩa vụ bán.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/sales/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Lock variant sale_stock, reserve required quantity, unique checkout key.
2. Use row lock on sale_stock, check available,on_hand/reserved, create stock_reservation with TTL in transaction.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S01: số lượng cuối=1; hai request song song một reserved, request còn lại 409, không oversell.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S01: số lượng cuối=1; hai request song song một reserved, request còn lại 409, không oversell
- **Đối chiếu regression:** S01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Concurrent checkout cannot oversell.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-08` — Reservation expiry/release

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S02

**1) Bối cảnh và mục tiêu nghiệp vụ**

Stock đang reserved do đơn chưa paid cần được giải phóng có điều kiện khi hết TTL/hủy.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__sales_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/sales/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Job release expired checkout holds (quá 30p `AWAITING_TRANSFER` chưa báo CK, hoặc bị từ chối/quá hạn `AWAITING_VERIFICATION` — 1A) and cancellations, idempotent.
2. Worker locked expiry, transition one-way, adjust reserved only once, handle concurrent verify/cancel race.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S02: expire và cancel cùng lúc không double-release; paid không bị expire release.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S02: expire và cancel cùng lúc không double-release; paid không bị expire release
- **Đối chiếu regression:** S02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Released once and available quantity accurate.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-09` — Create SaleOrder atomic

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Checkout phải tạo đúng một SaleOrder với items/snapshots/payment obligation/reservation; lỗi giữa chừng rollback.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/sales/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Checkout writes order, lines, stock reserve and related obligations.
2. Idempotency key per shopper/shop/action, transaction create SaleOrder+lines+reservation/payment pending, return order reference.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S03: double-click tạo một order; exception mid-transaction không để stock reserved mồ côi.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S03: double-click tạo một order; exception mid-transaction không để stock reserved mồ côi
- **Đối chiếu regression:** S03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** All-or-nothing failure rollback.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-10` — Manual payment state

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S07

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách chọn cash/chuyển khoản, tình trạng `PENDING` không được hiển thị là đã trả.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/sales/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Display bank instructions; confirm transfer after verification, not screenshot.
2. Separate sale payment state, manual bank verify action by staff, accounting reference and audit, COD policy if enabled.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S07: khách gửi ảnh thì vẫn UNVERIFIED; chỉ staff có quyền chuyển PAID khi nhận tiền thật.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S07: khách gửi ảnh thì vẫn UNVERIFIED; chỉ staff có quyền chuyển PAID khi nhận tiền thật
- **Đối chiếu regression:** S07 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Order not PAID before verified receipt.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-11` — Paid order stock decrement

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S04

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi order đã trả tiền/sẵn sàng fulfill thì reservation được CONSUMED và tồn được trừ duy nhất một lần.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/sales/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Deduct reserved on verified/fulfillment per ADR, movement ref.
2. Atomic stock reservation consumption → inventory_movement OUT → on_hand decrease on chosen transition; ADR chính xác.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S04: verify/fulfil retry không tạo hai OUT hay trừ stock 2 lần; reserved không âm.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S04: verify/fulfil retry không tạo hai OUT hay trừ stock 2 lần; reserved không âm
- **Đối chiếu regression:** S04 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No duplicate stock subtraction on retry.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-12` — Order cancellation and stock release

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hủy đơn phụ thuộc giai đoạn trả tiền/đóng gói/giao; phải xử lý stock và refund khác nhau.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/sales/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Before fulfilment cancel and release; after fulfilment policy tracked.
2. Define allowed cancellations by status, lock order/reservations, release if unconsumed, refund obligation if verified paid.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S05: cancel vs fulfil cạnh tranh chỉ 1 path thắng; đã giao không thể giả vờ chưa trừ hàng.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S05: cancel vs fulfil cạnh tranh chỉ 1 path thắng; đã giao không thể giả vờ chưa trừ hàng
- **Đối chiếu regression:** S05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No phantom stock returns, double release blocked.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-13` — Sale fulfilment workflow

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S09

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop cần thực hiện pick/pack và giao/nhận hàng bán, không dùng quy trình ReturnBatch QR thuê.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__sales_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/sales/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Staff prepare, pickup/deliver, mark completed, notification event.
2. Sale fulfilment with statuses, packed quantities, pickup/local delivery tracking, proof and failure transitions.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S09: không đánh COMPLETED trước delivery/collected; retry update không nhân đôi movement.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S09: không đánh COMPLETED trước delivery/collected; retry update không nhân đôi movement
- **Đối chiếu regression:** S09 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Delivered order never in unconfirmed status.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-14` — Sale return/refund flow

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S08

**1) Bối cảnh và mục tiêu nghiệp vụ**

Bán hàng trả lại khác thuê trả đồ: hoàn hàng phụ thuộc tình trạng và chính sách đổi trả riêng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/sales/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Return accepted units, stock disposition, verified refund ledger separate, và luồng tạo `Replacement SaleOrder` đổi size/màu kế thừa `unit_price_snapshot` cũ + cấn trừ tiền hoàn (6A).
2. SaleReturn request, received/inspected/restock or scrap, refund payment verified separate hoặc cấn trừ sang `Replacement SaleOrder` cùng mẫu khác size, actor audit and inventory movements.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- S08: hàng hỏng trả không tự cộng tồn; hàng đạt QC cộng lại một lần, refund không nhân đôi.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** S08: hàng hỏng trả không tự cộng tồn; hàng đạt QC cộng lại một lần, refund không nhân đôi
- **Đối chiếu regression:** S08 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Returns and refunds do not auto-add damaged stock.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-15` — Customer sale order history

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S06

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách cần xem đơn đã đặt và trạng thái thanh toán/giao, kể cả guest lookup nếu được chốt.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/sales/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Owner-only status query per user/contact; safe guest token policy.
2. Customer order history/details scoped by account/secure token, mask contacts, expose status timeline, cancellation request.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- User A không xem order của user B hoặc shop khác bằng UUID đoán được.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** User A không xem order của user B hoặc shop khác bằng UUID đoán được
- **Đối chiếu regression:** S06 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Order of customer A invisible to B.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-16` — Admin sale management API

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner/Staff cần xử lý đơn mua hằng ngày và đối soát bán hàng với số lượng còn lại.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/sales/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/sales/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/sales/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Search, status, filter, view money/stock trail.
2. Admin list/status search/detail/verify/fulfil/cancel/return endpoints with role permissions and evidence.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Chỉ đủ quyền mới verify paid hay refund; list theo trạng thái không lẫn rental orders.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Chỉ đủ quyền mới verify paid hay refund; list theo trạng thái không lẫn rental orders

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Tenant and staff permissions enforced.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-17` — Rate limit & duplicate order prevention

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Double-click và spam checkout gây double order dù không oversell; cần idempotency và throttle.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `sales/internal/application/CheckoutIdempotencyPolicy.java` | Idempotency được scope theo shop + user + key + request fingerprint; request trùng trả cùng kết quả. |
| `sales/internal/web/SaleCheckoutController.java` | 409 khi dùng lại key với payload khác; optional throttling, không khoá nhầm thao tác hợp lệ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Idempotency checkout and optional abuse guard.
2. Rate-limit expensive checkout, unique request idempotency keyed to buyer/shop, replay same payload response, mismatched replay 409.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- 100 repeated same key trả cùng order không tạo 100 reservations; key với payload khác bị reject.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** 100 repeated same key trả cùng order không tạo 100 reservations; key với payload khác bị reject
- **Đối chiếu regression:** S03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Same click/retry maps one order.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B11-18` — Sale tests S01–S10

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `sales` · **Phụ thuộc:** `B10-18` · **Test IDs:** S01-S10

**1) Bối cảnh và mục tiêu nghiệp vụ**

Sales là phần thiết kế mới nên 10 test chuyên biệt S01–S10 là bắt buộc trước BE gate.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/sales/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B11-18.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Concurrency, cancellation, refund, tenant/cart boundaries, payment.
2. Run simultaneous checkout, expiry, retry payment, cancel/fulfil race, returns/restock, tenant tamper, price manipulation.
3. **Quy tắc phase (khi liên quan):** Checkout server-side price; giữ stock atomic; idempotency; không có gateway tự động ở pilot; return QC mới nhập lại tồn.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Mỗi case assert order+stock_movements+reserved/on_hand và response; không chỉ nút FE đúng.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Mỗi case assert order+stock_movements+reserved/on_hand và response; không chỉ nút FE đúng
- **Đối chiếu regression:** S01-S10 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Sale test matrix complete in PostgreSQL.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn 4.C; blueprint §9.3 đánh dấu gap; SQL starter chưa có SaleOrder; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b12"></a>
## B12 — Waitlist, notification, reporting và back-office APIs

**Stage:** BACKEND · **Mục tiêu:** Outbox email/in-app không rollback booking đã commit, report tenant scoped · **Phase trước:** B11.

### A. Luồng nghiệp vụ / phạm vi

Thông báo booking, lịch trả và waitlist gửi qua email/in-app. Mạng SMTP lỗi không được kéo ngược booking đã commit. Waitlist chỉ gợi ý khi có hàng, không tự động hold.

Các dashboard và báo cáo phải phân biệt **đơn thuê/đơn bán**, **pending/verified payment**, doanh thu và nghĩa vụ ký quỹ.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** outbox_events(id,type,aggregate_id,payload,status,retry); notifications; audit_logs.
- **Bất biến bắt buộc:** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
- **Điều kiện kết thúc phase:** T15 pass; emails retry, reporting scoped và đầy đủ admin endpoints

### Phối hợp BE ↔ FE theo vertical slice

Sau `B12-06` tích hợp waitlist `F03-12`, theo reporting `F04-02/07`, alerts F02; V9 outbox tables là baseline, worker vẫn chưa code.

### C. Hướng dẫn từng task

### `B12-01` — Choose transactional outbox

**Ưu tiên:** P1 · **Ước lượng gốc:** 3h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Email không phải phần bắt buộc trong transaction booking; failed SMTP không được rollback giữ chỗ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__notification_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/notification/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Decide custom outbox OR Modulith Registry, not both.
2. Chọn custom transactional outbox hoặc Spring Modulith registry, một cơ chế; document event boundary and retry guarantees.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không triển khai hai event logs chồng nhau; booking vẫn success dù email server down.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không triển khai hai event logs chồng nhau; booking vẫn success dù email server down

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** ADR implementation exactly once pattern.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-02` — Outbox event persistence

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** T15

**1) Bối cảnh và mục tiêu nghiệp vụ**

Outbox event phải được ghi cùng transaction thay đổi booking/sale/finance để không mất thông báo sau commit.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__notification_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/notification/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Booking/finance/sale transaction writes outbox record.
2. Persist event_id/shop_id/type/payload minimal/status/retry count/occurredAt in same DB transaction.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Booking rollback không tồn event gửi nhầm; commit xong có event dù worker đang down.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Booking rollback không tồn event gửi nhầm; commit xong có event dù worker đang down
- **Đối chiếu regression:** T15 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Domain commit succeeds even when SMTP down.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-03` — Outbox publisher worker

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** T15

**1) Bối cảnh và mục tiêu nghiệp vụ**

Worker phải retry được email/notification sau crash mà không xử lý cùng event nhiều lần có hại.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__notification_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/notification/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Poll, lease, retry exponential, deadletter/manual retry, dedupe.
2. Poll pending with SKIP LOCKED, exponential backoff, idempotent handler, dead-letter state/log metrics.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hai worker cùng chạy không gửi duplicate harmful side effects; lỗi SMTP retry có giới hạn.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai worker cùng chạy không gửi duplicate harmful side effects; lỗi SMTP retry có giới hạn
- **Đối chiếu regression:** T15 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No duplicate email effect on rerun.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-04` — Email adapter and templates

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách cần email xác nhận, nhắc lịch, thay đổi/hủy; thông tin riêng phải được sanitize.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/notification/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Login verification, order confirmed, pickup due, refunded, sale order.
2. Email adapter templates (confirmed, pickup reminder, due, sale order, waitlist), locale VI, unsubscribe policy/credentials config.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Template sai email không lộ PII shop khác; provider timeout không ảnh hưởng booking committed.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Template sai email không lộ PII shop khác; provider timeout không ảnh hưởng booking committed

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Safe template escaping and test SMTP stub.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-05` — In-app notifications

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Thông báo trong app giúp staff biết conflict, đơn chờ duyệt và khoản cần đối soát.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `notification/internal/{application,infrastructure}/` hoặc `reporting/` | Outbox/notification jobs hoặc tenant-scoped read-only reporting. |
| `backend/src/test/java/com/dipxinh/notification/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** User inbox read/unread, shop scoped and pagination.
2. notifications table per user/shop/actor, read/unread, bulk mark seen, paging/authorization.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Một staff shop B không nhận thông báo booking A; notification retry không sinh bản sao vô hạn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Một staff shop B không nhận thông báo booking A; notification retry không sinh bản sao vô hạn

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No cross-shop read and duplicate event.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-06` — Waitlist CRUD

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Waitlist là mong muốn khách cho ngày/size đang hết, không tự tạo booking giữ QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/notification/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer opts-in for unit/variant + date, flexible notification policy.
2. CRUD waitlist_entries per shop/customer/variant/date, validate consent/contact, status lifecycle and unsubscribe.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Khách đăng waitlist không thấy hold/confirmed; cancel waitlist ngừng nhắc.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Khách đăng waitlist không thấy hold/confirmed; cancel waitlist ngừng nhắc

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Waitlist never holds QR.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-07` — Waitlist matching events

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi QR sẵn sàng hoặc hold hết hạn, tìm người quan tâm nhưng không hứa luôn còn đồ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__notification_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/notification/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** When unit available: notify without reservation.
2. Consume unitReady/holdExpired events, candidate matching, dedupe mail/notification, expiration of interest.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Thông báo đã gửi không khóa QR; nhiều event cùng thay đổi chỉ một thông báo cùng đợt.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Thông báo đã gửi không khóa QR; nhiều event cùng thay đổi chỉ một thông báo cùng đợt

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Multiple waitlisted users no artificial booking.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-08` — Reminder scheduler

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhắc trả đồ/quá hạn là thao tác theo Clock và timezone shop, thường dễ gửi trùng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__notification_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/notification/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Pickup/return/fitting/payment; timezone + idempotency.
2. Scheduler reminders pickup/return/fitting/payment due based config, dedupe keys and unsubscribed contact preferences.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Job restart không gửi 5 email cùng một mốc; chỉnh deadline không gửi nhắc theo ngày cũ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Job restart không gửi 5 email cùng một mốc; chỉnh deadline không gửi nhắc theo ngày cũ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No reminders after cancel/settle.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-09` — Customer dashboard APIs

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách cần xem tổng hợp thuê, mua, lịch thử và thông báo trong một tài khoản.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/notification/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** /me/rentals, /me/sales, fittings, waitlist, activity.
2. GET customer dashboard aggregates scoped by authenticated subject, not by arbitrary customer_id; pagination.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Khách cùng email ở shop A/B chỉ thấy dữ liệu được phép của mình.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Khách cùng email ở shop A/B chỉ thấy dữ liệu được phép của mình

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Only own customer data visible.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-10` — Shop dashboard KPI API

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner xem số đơn sắp giao/trả, còn hàng QR và tiền cần đối soát để vận hành hôm nay.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/notification/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Orders by status, units blocked, outstanding refunds, sales summary.
2. Aggregate KPIs per shop/timezone by domain counts, distinguish sale vs rental and pending vs verified payments.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Các số KPI cộng từ source data đúng, không lấy pending deposit làm revenue.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Các số KPI cộng từ source data đúng, không lấy pending deposit làm revenue

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Sum matches source DB, shop filtered.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-11` — Operations reporting exports

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop cần xuất báo cáo hoạt động/ tồn kho/ thu chi để kiểm đếm và đưa kế toán.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/notification/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** shop + authenticated customer + variant/qty + address/fulfilment + idempotency key.
- **Output:** quote tính lại server, order snapshot, stock reservation/movement; trạng thái và lỗi shortage cụ thể.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Basic daily CSV sales/rental/deposits, timezone normalization.
2. CSV exports per tenant date range with pagination/bounded request, audit downloads, encode values safely.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- CSV không lộ data shop khác; dữ liệu xuất khớp view DB và timezone VND.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** CSV không lộ data shop khác; dữ liệu xuất khớp view DB và timezone VND

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Export avoids sensitive columns & cross-tenant.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-12` — Audit log read query

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Quản lý cần truy ai sửa policy, ai xác minh bank, ai hoàn tiền, không cho chỉnh sửa audit.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/notification/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** shop/order/obligation/amount/currency/idempotency key, proof và role (nếu liên quan).
- **Output:** transaction + movement/ledger có reference, trạng thái pending/verified tách biệt; kết quả không đổi khi retry.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Who changed price/QR/refund and when, strict permissions.
2. Audit query list by actor/entity/event/time, redacted payload, permission and retention rule.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Staff không tự xóa audit logs; mỗi refund verified tra được lý do/phê duyệt.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Staff không tự xóa audit logs; mỗi refund verified tra được lý do/phê duyệt

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Append-only audit trail query correct.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-13` — Platform admin reporting

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Admin nền tảng quan tâm shop/subscription/invoice, không mặc định xem thông tin khách từng shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `notification/internal/{application,infrastructure}/` hoặc `reporting/` | Outbox/notification jobs hoặc tenant-scoped read-only reporting. |
| `backend/src/test/java/com/dipxinh/notification/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Shop trial, plans, usage counters, invoice states.
2. Aggregate tenant/plan counts, trial conversion, unpaid SaaS invoices, platform health with privacy boundary.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Platform report không tiết lộ tên khách, ảnh AI, chi tiết rental payments riêng của shop.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Platform report không tiết lộ tên khách, ảnh AI, chi tiết rental payments riêng của shop

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Platform metadata only, no unnecessary PII.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-14` — Public API performance baseline

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Public product and availability queries có thể chậm nếu join nhiều allocation/blocks theo khoảng thời gian.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/notification/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/notification/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/notification/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** request DTO với constraints và shop/membership resolve server-side.
- **Output:** response DTO, error code, status HTTP, paging/filter nếu list; cập nhật OpenAPI.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** DB indexes queries + representative pagination query plan.
2. Use explain analyze, load demo 1k+ units, index tenant/time, pagination, caching only safe read; record P95 baseline.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Truy vấn storefront có SQL plan hợp lý, không scan toàn tenant khi request một shop.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Truy vấn storefront có SQL plan hợp lý, không scan toàn tenant khi request một shop

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** API counts not N+1 in pilot data.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B12-15` — Notification failure test suite

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `notification` · **Phụ thuộc:** `B11-18` · **Test IDs:** T15

**1) Bối cảnh và mục tiêu nghiệp vụ**

Trên sản phẩm thực tế mạng/SMTP thỉnh thoảng hỏng; notification bắt buộc chịu được lỗi ngoài.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/notification/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B12-15.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** SMTP timeout, webhook? none, retry/dedupe, no rollback.
2. T15 test outbox transaction + provider timeout + retry + dedupe and deadletter; inspect DB event status.
3. **Quy tắc phase (khi liên quan):** Outbox không rollback transaction kinh doanh; retry/dedupe; báo cáo chỉ số verified thực thu, tách deposit liabilities.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Email fail không rollback booking, retries eventually deliver once under idempotency policy.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Email fail không rollback booking, retries eventually deliver once under idempotency policy
- **Đối chiếu regression:** T15 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T15 pass.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint C4, F4, UC-12, NOT-01; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="b13"></a>
## B13 — Backend hardening & API freeze gate

**Stage:** BACKEND · **Mục tiêu:** Contract freeze, concurrency/security/regression test, QA signoff trước release · **Phase trước:** B12.

### A. Luồng nghiệp vụ / phạm vi

Đây là cổng quan trọng nhất cho chiến lược BE-first: chứng minh từ API có thể vận hành hệ thống không cần màn React.

API freeze phải đi sau cả concurrency/tenant/security/financial tests. Không được dùng “API chạy trên Swagger” thay thế cho việc đối soát DB sau giao dịch thật.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** central error codes/problem details; Clock, Money, CorrelationId; infrastructure/test fixtures.
- **Bất biến bắt buộc:** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
- **Điều kiện kết thúc phase:** Gate BE xanh: T01–T15, T17–T24 và S01–S10; OpenAPI complete; blockers=0

### Phối hợp BE ↔ FE theo vertical slice

**G2 được giữ** là gate Backend API Ready/freeze **trước pilot**, tuyệt đối **không là điều kiện bắt đầu F01**; kiểm lại critical regressions khi FE đã chạy một phần.

### C. Hướng dẫn từng task

### `B13-01` — Coverage audit endpoints

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

BE-first đòi API đủ cho tất cả màn FE trước khi bắt đầu code React.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/shared/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Map all UC-01–UC-13 and sale checkout to implemented controller/service.
2. Inventory every planned screen/action against OpenAPI endpoints and request/response/error examples; gap ownership by module.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không có màn Shop Dashboard/Storefront/Admin bắt buộc nào thiếu API hoặc field thiết yếu.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không có màn Shop Dashboard/Storefront/Admin bắt buộc nào thiếu API hoặc field thiết yếu

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Không có missing pilot P0/P1 endpoint.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-02` — Spring Modulith boundary & dependencies

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Trong quá trình code dài có nguy cơ module import lẫn nhau khiến việc test và nâng cấp khó.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B13-02.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Run architecture tests; remove cross-module repositories misuse.
2. Run Spring Modulith verify/ArchUnit, dependency graph, ensure public APIs/events, no cycles; document exceptions.
3. Viết migration/kiểm chứng cấu trúc hoặc architecture test đúng phạm vi task; chạy với DB/CI sạch và xác minh việc nâng cấp không phá quan hệ dữ liệu hiện có.
4. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
5. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Module finance không trực tiếp sửa booking repository; CI fail nếu vi phạm.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Module finance không trực tiếp sửa booking repository; CI fail nếu vi phạm

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Build verifies module boundaries.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-03` — Idempotency and transaction review

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** T01;T09;S01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Transaction boundaries quan trọng hơn happy-path: hold, refund, sale stock, idempotency.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/shared/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Walk through hold/refund/sale order unique/locks.
2. Audit all mutations for lock/isolation, retries, uniqueness, timeouts and rollback behavior; draw critical sequences.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Hỏng ở giữa action không để trạng thái partial; concurrent request không tạo double side effect.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hỏng ở giữa action không để trạng thái partial; concurrent request không tạo double side effect
- **Đối chiếu regression:** T01, T09, S01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Race test under load and retry passes.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-04` — Tenant authorization penetration suite

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** T04;T22;S06

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một lỗi tenant isolation ở export/detail có thể làm rò toàn bộ khách shop khác.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B13-04.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Guess IDs by shop/user/role, header tamper and slug traversal.
2. Run cross-shop resource enumeration, nested ID tamper, filters/exports, staff permissions, object keys.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- T04/S06 pass, không leak body hay data counts của shop B.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T04/S06 pass, không leak body hay data counts của shop B
- **Đối chiếu regression:** T04, T22, S06 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No unauthorized reads/writes.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-05` — Security auth regression

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** T17-T24

**1) Bối cảnh và mục tiêu nghiệp vụ**

Auth phải hoạt động trong browser thật với cookie, CSRF và refresh rotation khi FE lên.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B13-05.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Replay, single flight concurrent refresh, CSRF, session revocation.
2. Rerun T17–T24, verify SameSite/Secure/Path/sid revocation, role revoked and brute-force protection.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- No expired JWT access, no refresh replay bypass, concurrent refresh mitigation documented for FE.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** No expired JWT access, no refresh replay bypass, concurrent refresh mitigation documented for FE
- **Đối chiếu regression:** T17-T24 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T17–T24 green.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-06` — Financial reconciliation audit

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** T08-T11

**1) Bối cảnh và mục tiêu nghiệp vụ**

Phải đối chiếu số tiền thực nhận/đã hoàn, khoản pending và ledger ký quỹ ở cuối API journey.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/shared/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Check amounts, refund reserved/verified, payment history immutability.
2. Write reconciliation queries for obligations, transactions, movements and refund reservations; detect negative/unbalanced.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không có over-refund, over-applied charge, pending counted as paid hay orphan movements.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không có over-refund, over-applied charge, pending counted as paid hay orphan movements
- **Đối chiếu regression:** T08-T11 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T08–T11 pass with zero inconsistent ledger.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-07` — Inventory SQL concurrency smoke

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** T01;S01;S02

**1) Bối cảnh và mục tiêu nghiệp vụ**

SQL constraints phải chịu load đồng thời, test chạy thực PostgreSQL không phải stub.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/shared/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** 20 parallel holds, checkout variants, cancellation release.
2. Run load smoke against unit allocation GiST and sale_stock row locks at configured parallelism; record conflict codes.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Concurrency không tạo duplicate QR slot/negative sale_stock hoặc deadlock không được xử lý.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Concurrency không tạo duplicate QR slot/negative sale_stock hoặc deadlock không được xử lý
- **Đối chiếu regression:** T01, S01, S02 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No overbooking or oversell, expected 409.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-08` — File and object storage security

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ảnh sản phẩm public khác ảnh biên bản và giấy tờ riêng của khách; object key không là quyền.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``domain/` | Aggregate/state/value object + business invariants phù hợp nhiệm vụ. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/command/query kết hợp policy và transaction boundary. |
| `backend/src/main/java/com/dipxinh/shared/internal/``infrastructure/persistence/` | Repository/DB adapter, lock/index hoặc migration khi thay đổi lược đồ. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Content scan policy, max file size, signed URL scope, no direct public AI images.
2. Test signed/private URLs, ownership, MIME/size, malware policy if available, object reference cleanup.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Đổi objectKey sang shop B trả 403; public URL không truy xuất proof/private assets.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Đổi objectKey sang shop B trả 403; public URL không truy xuất proof/private assets

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Tenant leaks and unsafe file types rejected.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-09` — Database migration from empty & previous

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

DB có thể migrate từ trống và từ dữ liệu phiên bản trước mà không mất lịch sử payment.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/resources/db/migration/Vxxx__<feature>.sql` | Định nghĩa DDL/constraints/indexes/migration rõ thứ tự; review không mất dữ liệu. |
| `backend/src/test/java/com/dipxinh/shared/MigrationIntegrityIT.java` | Khởi tạo PostgreSQL trống, chạy Flyway và assert FK/unique/check/index có tác dụng. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Run Flyway in clean DB and from prev release, verify checksum.
2. Flyway baseline, sequential upgrade in test DB with sample old data, backup/rollback strategy and dry-run.
3. Viết migration/kiểm chứng cấu trúc hoặc architecture test đúng phạm vi task; chạy với DB/CI sạch và xác minh việc nâng cấp không phá quan hệ dữ liệu hiện có.
4. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
5. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không sửa migration đã applied; schema diff hợp lý, lịch sử và FK vẫn nguyên.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không sửa migration đã applied; schema diff hợp lý, lịch sử và FK vẫn nguyên

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No destructive migration without plan.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-10` — Static analysis & dependency audit

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Dependencies Spring/JS bên ngoài có CVE và cấu hình không an toàn cần phát hiện trước pilot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/`, `docs/qa/`, `docs/api/` | Harden contract, kiểm thử bảo mật/hiệu năng và biên bản gate đóng BE. |
| `backend/src/test/java/com/dipxinh/shared/` | Test có thể lặp lại cho hành vi và lỗi quan trọng. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** formatter/lint, vulnerable deps review, secret scanning.
2. Run dependency audit, static code scan, Java formatting/checkstyle, secret scan, remediate high-risk findings.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Không còn lộ secret, dependency known-critical chưa có mitigation hoặc policy waiver.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không còn lộ secret, dependency known-critical chưa có mitigation hoặc policy waiver

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No critical unmitigated dependency.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-11` — Observability baseline metrics

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi vận hành phải thấy booking conflict, outbox fail, refund anomaly và lỗi auth kịp thời.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Scheduled processor/use case có idempotency, retry và trạng thái xử lý rõ ràng. |
| `backend/src/main/resources/db/migration/Vxxx__shared_event.sql` | Bảng/lược đồ hỗ trợ retry/locking (chỉ khi thật sự cần). |
| `backend/src/test/java/com/dipxinh/shared/` | Kiểm tra chạy lại job, conflict, lỗi ngoài và trạng thái DB. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Health, error class counts, token abuse, retry metrics, no personal data in logs.
2. Actuator readiness/liveness, correlation ids, metrics p95/4xx/5xx, critical business counters, sanitize logging.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Kịch bản refund conflict tạo metric, không log số thẻ/mật khẩu/token.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Kịch bản refund conflict tạo metric, không log số thẻ/mật khẩu/token

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Dashboard can identify fail states.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-12` — API contract examples/version freeze

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

FE sẽ implement theo hợp đồng cố định; sửa API bừa bãi sau đây làm trễ project.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/shared/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Publish OpenAPI + saved collection, error codes, sample payload, authorization.
2. Freeze versioned OpenAPI, response samples, error catalog, pagination, money/time, cookie auth; review FE screen map.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Import OpenAPI generated typed client build không lỗi; mọi breaking change sau gate có ADR.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Import OpenAPI generated typed client build không lỗi; mọi breaking change sau gate có ADR

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** React client can be built from stable contract.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-13` — Performance budget benchmark

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

VPS giá rẻ cần đo đáp ứng với dữ liệu shop thực trước khi đặt kỳ vọng SLA.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/shared/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Simulate shop load, p95 DB/API, record VPS limits not assumed.
2. Seed representative dataset, measure latency on booking/checkout/search, DB pool usage, query/index tuning.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Có số baseline và máy đo cụ thể; chưa cam kết uptime/p95 theo cảm tính.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Có số baseline và máy đo cụ thể; chưa cam kết uptime/p95 theo cảm tính

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Measured baseline recorded, critical endpoints acceptable for pilot.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-14` — Backend end-to-end vertical API journey

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Cần chứng minh cả luồng API không cần FE: chủ shop nhập QR, khách đặt, trả đồ, đối soát.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/shared/internal/``web/` | Controller/DTO: URL, method, validation, response/error codes, permission của task. |
| `backend/src/main/java/com/dipxinh/shared/internal/``application/` | Use case/service: gọi đúng dependency, kiểm trạng thái, transaction/idempotency khi ghi. |
| `backend/src/test/java/com/dipxinh/shared/` | Happy-path, invalid/forbidden, tenant scope và retry theo loại endpoint. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Shop registration → product/QR → rent/pay → return/refund → sale checkout/stock → invoice.
2. Script API-only journey create owner/shop/product/unit → quote/hold/confirm → handover/return → incident/settlement/refund; sale checkout separately.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- Collection chạy từ DB mới qua hai shop; ledger/quota/stock cuối luồng đối soát khớp.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Collection chạy từ DB mới qua hai shop; ledger/quota/stock cuối luồng đối soát khớp

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Full API-only demo with screenshots/logs pass.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

### `B13-15` — Exit gate sign-off

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `shared` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Gate G2 là Backend API Ready/sign-off trước pilot và API freeze, KHÔNG là điều kiện để bắt đầu frontend; thiếu critical test thì không thể ký gate phát hành.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/test/java/com/dipxinh/shared/` | Test suite/fixtures với tên mô tả hành vi thực tế; Postgres Testcontainers nếu cần giao dịch. |
| `docs/qa/B13-15.md` | Ghi test IDs, Given–When–Then, cách tái hiện, command chạy lại và evidence CI. |

**3) Input / output / contract phải xác định**

- **Input:** source backend, dữ liệu test/fixture, OpenAPI và checklist của các module đã hoàn thiện.
- **Output:** test report và bằng chứng review/gate; mọi lỗi blocking được phân loại và sửa hoặc hoãn có quyết định.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** All critical tests, zero P0 bugs; lock known limitations into issue tracker.
2. Collect CI logs, OpenAPI, coverage, T01–T15+T17–T24/S01–S10, zero P0 bugs, approved waivers, API freeze tag.
3. **Quy tắc phase (khi liên quan):** Để khóa G2 trước pilot, concurrency/tenant/finance regression và OpenAPI contract phải đạt; FE được khởi động từ B01 scaffold và kiểm tra theo slice, không cần chờ G2.
4. **Phạm vi dữ liệu:** bảo vệ `shop_id` + role khi thuộc shop; với API ghi, ghi rõ transaction boundary, optimistic/pessimistic lock và idempotency nếu nghiệp vụ cần.

**5) Edge cases / xử lý lỗi**

- G2 ký trước pilot có link test evidence của các ca rủi ro; T16 AI không chặn pilot; F01/F02/F03 đã có thể làm trước G2.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** G2 pass có link evidence của các ca rủi ro; T16 AI không chặn pilot

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** BE_READY.md signed and freeze tagged.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit code/migration; CI test run; OpenAPI hoặc SQL checks nếu có. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9–10, test T01–T24; sales add-on; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="f01"></a>
## F01 — Frontend foundation, design system và Auth UI

**Stage:** FRONTEND · **Mục tiêu:** Typed HTTP, refresh single-flight, design system, common layouts và route guards · **Bắt đầu:** sau khi B01 scaffold chạy; Auth integration tăng dần cùng B02/B03; **không chờ B13**.

### A. Luồng nghiệp vụ / phạm vi

Frontend khởi công phần khung ngay sau khi B01 scaffold đủ chạy (không chờ G2); mỗi màn hình nối API thật khi contract BE liên quan có sẵn. Ba sản phẩm (shop dashboard, storefront, platform admin) dùng cùng design system và typed API client.

Client lưu access token trong memory, refresh qua HttpOnly cookie, single-flight để tránh refresh replay. `shop_id` và role chỉ là context hiển thị, server mới là nguồn quyền.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** central error codes/problem details; Clock, Money, CorrelationId; infrastructure/test fixtures.
- **Bất biến bắt buộc:** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.
- **Điều kiện kết thúc phase:** Route shells + UI primitives chạy, auth refresh single-flight hoạt động

### Phối hợp BE ↔ FE theo vertical slice

F01 shell/theme/router bắt đầu sau B01 scaffold; auth client kết nối B02 khi sẵn; không phụ thuộc B13, ưu tiên FE test local API ngay.

### C. Hướng dẫn từng task

### `F01-01` — Khởi tạo React/Vite/TypeScript

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `auth` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

React/Vite shell bắt đầu sau khung B01; dùng mock adapter cho UI khi API chưa có nhưng phải tích hợp và test với API thật ngay khi endpoint ổn định. Client không sở hữu luật nghiệp vụ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f01-01.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Strict TS lint, prettier, test runner, environment profiles.
2. Create Vite React TS strict, eslint/prettier, env typing, tests/build scripts and directory conventions by feature.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- npm install/build/test từ clean checkout, production bundle không chứa BE secrets.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** npm install/build/test từ clean checkout, production bundle không chứa BE secrets

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** npm run build/test pass.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-02` — Tailwind + shadcn/ui theme

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `auth` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ba ứng dụng có thể dùng chung màu sắc và component nhưng luồng nghiệp vụ khác nhau.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Tokens typography spacing and components; responsive baseline.
2. Tailwind tokens, shadcn/ui Button/Form/Dialog/Table/Toast, dark/light if needed, responsive typography and accessible contrast.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- Form lỗi/empty/loading rõ; component có keyboard support và không gây layout break mobile.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Form lỗi/empty/loading rõ; component có keyboard support và không gây layout break mobile

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Reusable button/form/dialog/table components.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-03` — Thiết lập routes cho 3 sản phẩm

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `auth` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

URL `/shop/{slug}` public, `/dashboard/...` shop staff, `/admin/...` system admin không thể chung một auth guard mơ hồ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** /shop/:slug storefront, /dashboard/:shopSlug, /platform admin.
2. React Router routes/layouts, protected shop context, public/store/customer routes, 404/403 and deep-link refresh.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- Khách mở storefront không bị bắt login vô lý; staff mở admin route bị chặn đúng quyền.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Khách mở storefront không bị bắt login vô lý; staff mở admin route bị chặn đúng quyền

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Correct public/private layout separation.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-04` — Typed API client from OpenAPI

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `auth` · **Phụ thuộc:** `B01-13` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Frontend cần kiểu dữ liệu API đồng nhất: nếu backend thay status enum build phát hiện sai.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Generate/update REST types, envelope errors, base URL /v1.
2. Generate typed client from frozen OpenAPI, map problem details, auth headers and data shape; no hard-coded duplicate types.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- TypeScript strict build pass; API version mismatch hiển thị lỗi hoặc fail build rõ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** TypeScript strict build pass; API version mismatch hiển thị lỗi hoặc fail build rõ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No any/bypass validation in main client.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-05` — Access token memory storage

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `auth` · **Phụ thuộc:** `B02-04` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Access JWT để memory, refresh chỉ qua HttpOnly cookie; không lưu JWT vào localStorage.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** No localStorage, no raw refresh JS read; attach Bearer.
2. Auth context in-memory token, session bootstrap refresh strategy, logout clears state, no persistent access token.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- Mở DevTools localStorage/sessionStorage không có token; reload khôi phục login đúng cookie policy.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Mở DevTools localStorage/sessionStorage không có token; reload khôi phục login đúng cookie policy

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Reload requires secure cookie refresh.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-06` — Single-flight refresh interceptor

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `auth` · **Phụ thuộc:** `B02-06` · **Test IDs:** T19

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhiều API 401 cùng lúc phải chỉ kích hoạt một refresh, tránh backend nhận replay token cũ rồi revoke session.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/shared/api/auth-refresh.ts` | Single-flight Promise cho refresh; lock/replay-safe; logout nếu refresh bị 401. |
| `frontend/src/shared/api/http-client.ts` | Interceptor chỉ retry request an toàn một lần; không leak cookie/token vào console. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** One refresh operation for concurrent 401 requests; handle reuse logout.
2. Single-flight promise queue, call refresh once, replay eligible requests once, handle rotation failure/logout, csrf and origin.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- T19: 20 request đồng thời khiến tối đa một refresh; không vòng lặp infinite 401.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** T19: 20 request đồng thời khiến tối đa một refresh; không vòng lặp infinite 401
- **Đối chiếu regression:** T19 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 20 simultaneous 401 do not cause replay cascade.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-07` — Auth forms + profile

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `auth` · **Phụ thuộc:** `B02-03` · **Test IDs:** T17-T24

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner/Staff/Customer cần biểu mẫu login, register và thông tin phiên rõ khi session hết hạn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Login/register/reset/manage sessions UI, loading/error state.
2. Login/register/verify/reset as BE supports, error mapping, profile and active shop selection, logout current/all.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- Sai mật khẩu không lộ chi tiết; session revoked chuyển về login, không giữ dữ liệu shop cũ trên màn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Sai mật khẩu không lộ chi tiết; session revoked chuyển về login, không giữ dữ liệu shop cũ trên màn
- **Đối chiếu regression:** T17-T24 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Session list and logout all work.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-08` — RBAC route/menu guard

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `auth` · **Phụ thuộc:** `B03-04` · **Test IDs:** T22

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ẩn menu theo quyền để dễ dùng, nhưng API vẫn bảo vệ thật; FE không tự nhận role là authority.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Permissions from /me and shop membership, do not claim UI guard enough.
2. Render nav/action permission from /me, active shop, forbidden route, invalidated memberships handling.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- Gỡ quyền REFUND_APPROVE làm mất nút và request trực tiếp nhận 403 nếu cố gửi.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Gỡ quyền REFUND_APPROVE làm mất nút và request trực tiếp nhận 403 nếu cố gửi
- **Đối chiếu regression:** T22 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Hidden nav and backend 403 handled consistently.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-09` — React Query cache strategy

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `auth` · **Phụ thuộc:** `B01-13` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Sau đổi QR/hoàn tiền, cache stale khiến nhân viên nhìn sai lịch hoặc số dư.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Query keys include shop slug/user, invalidate on mutation, loading/errors.
2. Define React Query keys by shop/user/filters, invalidate booking/stock/finance on mutations, staleTime & retries safe.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- Chuyển shop không hiển thị cache shop trước; refund verify cập nhật số dư sau success.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Chuyển shop không hiển thị cache shop trước; refund verify cập nhật số dư sau success

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Switching shop never flashes stale data.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-10` — Form validation & notifications

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `auth` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Form cần chặn sai dữ liệu sớm nhưng BE phải kiểm lại; error từ API cần hiển thị dễ hiểu.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** React Hook Form + Zod, validation map and toasts.
2. Zod or schema resolver for dates/qty/money/address, form error mapping 400/409/403, loading and duplicate-submit guards.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- Hết hàng 409 cho chọn lại; số lượng âm ngăn submit; disable double-click khi đang xử lý.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Hết hàng 409 cho chọn lại; số lượng âm ngăn submit; disable double-click khi đang xử lý

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Server field errors displayed appropriately.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-11` — Mobile navigation and accessibility

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `auth` · **Phụ thuộc:** `B01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên thường quét QR bằng điện thoại, không phải chỉ màn hình laptop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/auth/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/auth/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Keyboard, focus, screenreader labels, responsive breakpoints.
2. Responsive nav, touch targets, visible focus, readable tables, QR camera permission/fallback text input, keyboard nav.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- 360px view không vỡ layout; nhập QR bằng tay được khi camera bị từ chối.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** 360px view không vỡ layout; nhập QR bằng tay được khi camera bị từ chối

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** All route shells usable on phone.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F01-12` — Frontend CI and MSW tests

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `auth` · **Phụ thuộc:** `B01-14` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

UI không nên hồi quy khi sửa feature; MSW dùng mock API theo contract nhưng end-to-end vẫn gọi staging thật.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f01-12.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** eslint, TS build, unit/component test, API mocks.
2. CI lint/typecheck/build/unit/component tests, MSW handlers aligned OpenAPI, no secrets, screenshot or regression basics.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không lưu refresh token trong storage browser; retry refresh single-flight; API types theo OpenAPI.

**5) Edge cases / xử lý lỗi**

- PR có FE type error hoặc test fail báo đỏ; mocks không che contract mismatches.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** PR có FE type error hoặc test fail báo đỏ; mocks không che contract mismatches

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** CI front build green.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Người dùng chọn React/TypeScript/Vite/Tailwind/shadcn; Auth blueprint; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="f02"></a>
## F02 — Shop Dashboard (Owner, Manager, Staff)

**Stage:** FRONTEND · **Mục tiêu:** Owner/Manager/Staff thao tác theo permission; không dùng fake amount/stock · **Phase trước:** F01.

### A. Luồng nghiệp vụ / phạm vi

Đối tượng dùng chính là shop có 3–15 nhân viên. Từng màn phải hỗ trợ thao tác hàng ngày: nhập QR, duyệt thuê, giao, quét trả, QC, nhập phí và hoàn tiền; đồng thời xử lý đơn mua.

Không cho UI gọi trực tiếp business rules thay BE. Sau action tiền/QR phải invalidate cache và hiển thị trạng thái server cuối cùng.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** central error codes/problem details; Clock, Money, CorrelationId; infrastructure/test fixtures.
- **Bất biến bắt buộc:** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.
- **Điều kiện kết thúc phase:** Nhân viên chạy end-to-end qua giao diện dashboard, không phải Swagger

### Phối hợp BE ↔ FE theo vertical slice

Xây từng màn hình sau **endpoint BE cùng nghiệp vụ**, không cần đợi cả B03-B12 hoặc F01-12 nếu shell đủ; dashboard dùng contract đã xác thực.

### C. Hướng dẫn từng task

### `F02-01` — Dashboard overview & navigation

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `dashboard` · **Phụ thuộc:** `B03-02` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Màn hình shop giúp nhân viên thấy việc phải làm hôm nay, thay vì chỉ một dashboard doanh thu.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** KPI metrics, tasks pending, activity, role-specific menus.
2. Render today pickups/returns, pending approvals, conflicts, pending payments, nav by permission; loading/empty states.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Owner thấy KPI đúng từ API; Staff không thấy KPI tài chính vượt quyền.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Owner thấy KPI đúng từ API; Staff không thấy KPI tài chính vượt quyền

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Overview reflects shop scoped data.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-02` — Shop setup/profile

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `dashboard` · **Phụ thuộc:** `B03-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner cấu hình slug, giờ mở, buffer, số điện thoại, điều kiện thuê ảnh hưởng trực tiếp khách.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Name/logo/policy/timezone/contact/online bank transfer info.
2. Forms shop profile/policies with version and warning snapshot past orders, validation and save/audit feedback.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Save policy hiện trên storefront mới; đơn thuê confirmed trước vẫn dùng snapshot cũ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Save policy hiện trên storefront mới; đơn thuê confirmed trước vẫn dùng snapshot cũ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Save and reload config verified.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-03` — Staff management

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B03-08` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Quản lý nhân viên cần mời, gán role, khóa truy cập và hiểu quota đang dùng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Invite, member list, role/permissions editor, quota feedback.
2. Invite staff UI, membership table, role capabilities, disable/resend, quota usage/status.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Không cho remove owner cuối; staff bị khóa không tiếp tục thao tác qua tab đang mở.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Không cho remove owner cuối; staff bị khóa không tiếp tục thao tác qua tab đang mở

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Unauthorized staff cannot grant privileges.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-04` — Catalog categories/products

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B05-02` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Staff nhập danh mục/mẫu trang phục, publish để khách xem, archive khi hết hàng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** List/filters, create/edit/archive, photo gallery.
2. CRUD category/product screens, upload image, published/archived toggles, pagination, validation.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Thêm Product thuê xuất hiện storefront đúng shop; product unpublished chỉ hiện dashboard.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Thêm Product thuê xuất hiện storefront đúng shop; product unpublished chỉ hiện dashboard

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Product CRUD stable with validation.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-05` — Variants, measurements, bundles

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B05-03` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Size/màu, số đo, combo ảnh hưởng hiển thị và khả dụng theo nhiều QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Variant grid, combo editor, size guide and stock separation.
2. Variant editors, measurement unit labels, bundle component pickers and price/availability preview.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Combo thiếu 1 component báo không sẵn sàng; variant khác shop không chọn được.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Combo thiếu 1 component báo không sẵn sàng; variant khác shop không chọn được

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Bundle component changes validated.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-06` — QR units inventory

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B06-04` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên nhập từng chiếc QR, quét, thay trạng thái, in nhãn và đối chiếu số lượng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Import/generate QR, labels, search/scan, states, adjustments.
2. RentalUnit create/import/list/QR label print, scan camera fallback, physical condition, quota info.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Tạo 5 chiếc khác QR; scan đúng hiện unit, scan đã archived có nhãn cảnh báo.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Tạo 5 chiếc khác QR; scan đúng hiện unit, scan đã archived có nhãn cảnh báo

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Staff can enter 20 units, print/scan QR.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-07` — Availability calendar

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `dashboard` · **Phụ thuộc:** `B06-11` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Calendar phải biểu diễn khoảng đã held/confirmed và block giặt/hỏng, không biến màu thành nguồn dữ liệu mới.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** By date, variant, QR, buffers, booking conflict indicator.
2. Show per-unit/variant timeline, available/unavailable status and legend, filter date, conflict badge and tooltip.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Hai lịch adjacent hiển thị đúng; damage flag không tự xóa confirmed booking tương lai.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Hai lịch adjacent hiển thị đúng; damage flag không tự xóa confirmed booking tương lai

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Unavailable unit visually explained.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-08` — Rental order board/detail

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B08-14` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Nhân viên cần duyệt đơn, xem QR đã gán và tiền chưa xác minh trước confirm.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Filters, status, customer info, price snapshots, permission actions.
2. Order board list by status/date, detail customer/items/pickup/return/hold expiry, approval actions and permission.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- PENDING_REVIEW không hiển thị là đã giữ hàng; hold expired không còn nút confirm.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** PENDING_REVIEW không hiển thị là đã giữ hàng; hold expired không còn nút confirm

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Manager confirms eligible orders.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-09` — Booking amendment/reschedule UI

**Ưu tiên:** P1 · **Ước lượng gốc:** 7h · **Module:** `dashboard` · **Phụ thuộc:** `B08-17` · **Test IDs:** T03;T12

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đổi size/lịch là transaction có thể thất bại và phải giữ giá/QR cũ trên màn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Change size/QR/time, audit reason, show failures.
2. Amendment form with availability preview, delta price, reason/approval, optimistic update only after success.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- 409 đổi QR không xoá chi tiết đơn cũ; rollback UI hiển thị hợp đồng ban đầu.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** 409 đổi QR không xoá chi tiết đơn cũ; rollback UI hiển thị hợp đồng ban đầu
- **Đối chiếu regression:** T03, T12 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Conflict displays 409, preserves prior booking.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-10` — Pickup/return QR screens

**Ưu tiên:** P1 · **Ước lượng gốc:** 7h · **Module:** `dashboard` · **Phụ thuộc:** `B09-04` · **Test IDs:** T07

**1) Bối cảnh và mục tiêu nghiệp vụ**

Luồng quét nhận/trả là công việc hiện trường cần thao tác nhanh từng QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Mobile-friendly scanner and manual fallback, partial return.
2. Handover & ReturnBatch screens with camera/manual QR, scan status, batch count, duplicate warnings, proof upload.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Đơn 10 QR trả 8 rồi 2 hiển thị số còn lại; quét cùng QR 2 lần báo lỗi nhẹ.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Đơn 10 QR trả 8 rồi 2 hiển thị số còn lại; quét cùng QR 2 lần báo lỗi nhẹ
- **Đối chiếu regression:** T07 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 8/10 units then 2 works in UI.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-11` — Inspection + conflicts

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B09-09` · **Test IDs:** T05;T06

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đồ trả còn giặt/hỏng ảnh hưởng lịch khách sau, manager phải giải quyết xung đột ngay.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** PASS/CLEAN/DAMAGE, expected/actual ready, affected future bookings.
2. Inspection checklist per QR, expected/actualReadyAt, damage evidence, conflict queue, reroute/close actions.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Không nút 'ready' trước QC; damage cảnh báo affected confirmed orders mà không tự cancel.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Không nút 'ready' trước QC; damage cảnh báo affected confirmed orders mà không tự cancel
- **Đối chiếu regression:** T05, T06 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Staff resolves rather than auto-cancel.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-12` — Fitting/calendar/alteration

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B09-13` · **Test IDs:** T13

**1) Bối cảnh và mục tiêu nghiệp vụ**

Lịch thử không giữ hàng, còn chỉnh sửa lại chặn trạng thái sẵn sàng của QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Fitting capacity slots, alterations, cleaning status UI.
2. Fitting calendar capacity and create/reschedule, alteration forms and restore QC flow.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Slot 2/2 không cho book; chọn lịch thử không tạo hold QR; alteration pending chặn available.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Slot 2/2 không cho book; chọn lịch thử không tạo hold QR; alteration pending chặn available
- **Đối chiếu regression:** T13 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Capacity errors handled and retry clear.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-13` — Delivery task dispatch view

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `dashboard` · **Phụ thuộc:** `B09-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hình thức giao đi/nhận về độc lập và cập nhật bởi staff, chưa có carrier integration.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Outbound/return delivery independent methods/statuses.
2. Delivery list grouped OUTBOUND/RETURN, assignment, address, milestones, failure notes, proof photo.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Đơn giao tận nơi nhưng trả tại shop chỉ có outbound delivery task.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Đơn giao tận nơi nhưng trả tại shop chỉ có outbound delivery task

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Staff can track local fulfilment.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-14` — Finance reconciliation screens

**Ưu tiên:** P1 · **Ước lượng gốc:** 7h · **Module:** `dashboard` · **Phụ thuộc:** `B10-15` · **Test IDs:** T09;T10

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tài chính shop cần phân biệt thu thật, tiền còn thiếu, ký quỹ phải trả và refund đang xử lý.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Payment pending/verified, obligations and separated deposit ledger.
2. Finance tables by obligation/payment, pending/verified, reconciliation and exports, actions gated by permissions.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Payment pending không lên cột đã thu; tổng deposit liability đúng API.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Payment pending không lên cột đã thu; tổng deposit liability đúng API
- **Đối chiếu regression:** T09, T10 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Never display pending refund as paid.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-15` — Incident/charge and refunds UI

**Ưu tiên:** P1 · **Ước lượng gốc:** 7h · **Module:** `dashboard` · **Phụ thuộc:** `B10-11` · **Test IDs:** T08;T11

**1) Bối cảnh và mục tiêu nghiệp vụ**

Staff ghi proposed fee và người có quyền final/refund; không được lẫn khoản phí đề xuất với tiền đã thu.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Proposed vs final fees, permission modal, partial refund reason.
2. Incident form with evidence/proposed→final, charge apply, partial refund reason/approval and verify transfer states.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Đề xuất phí 300k chưa thành nghĩa vụ; pending refund không ghi đã hoàn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Đề xuất phí 300k chưa thành nghĩa vụ; pending refund không ghi đã hoàn
- **Đối chiếu regression:** T08, T11 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No over-refund; confirmation prompts.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-16` — Sale order management + stock adjustments

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `B11-16` · **Test IDs:** S04;S05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Đơn bán từ storefront vào shop dashboard; nhân viên phải đóng gói/giao/thu tiền và sửa tồn có lý do.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Sale queue, payment confirmation, fulfilment, returns.
2. Sale queue/payment verification/fulfilment/returns screens and stock adjustment modal with movement evidence.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Một đơn paid không bị trừ kho hai lần khi nhân viên reload/click lại.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Một đơn paid không bị trừ kho hai lần khi nhân viên reload/click lại
- **Đối chiếu regression:** S04, S05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Checkout order visible, stock trail correct.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-17` — Plan/quota/settings/notifications UI

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `dashboard` · **Phụ thuộc:** `B04-08` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner theo dõi gói đang dùng, quota và notification; không vô tình chỉnh invoice SaaS bằng finance shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/dashboard/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/dashboard/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Trial/Starter/Growth, invoice manual and reminders config.
2. Plan usage/settings, renewal request, SaaS invoice status, notification inbox and audit trails.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Shop expired vẫn có nút xử lý return/refund; không cho tăng QR vượt quota.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Shop expired vẫn có nút xử lý return/refund; không cho tăng QR vượt quota

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Owner can view plan and entitlement.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F02-18` — Dashboard role/UX component tests

**Ưu tiên:** P1 · **Ước lượng gốc:** 6h · **Module:** `dashboard` · **Phụ thuộc:** `F01-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Vai trò khác nhau thấy nút và dữ liệu khác nhau; các thao tác mobile quan trọng phải được test.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f02-18.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Permissions, loading/error/offline retry, responsive testing.
2. Component/RTL tests owner/manager/staff, form errors, stale cache, scan manual fallback, forbidden routes.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Mọi component phải theo tenant/role hiện tại; backend vẫn kiểm quyền; không đánh dấu verified từ client đơn phương.

**5) Edge cases / xử lý lỗi**

- Không có action trái quyền visible; BE vẫn reject direct requests khi mock UI bypass.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Không có action trái quyền visible; BE vẫn reject direct requests khi mock UI bypass

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Main workflows covered with component tests.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint roles, UC-01–13; Shop dashboard; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="f03"></a>
## F03 — Customer Storefront và checkout

**Stage:** FRONTEND · **Mục tiêu:** Rental booking và Sale checkout qua real API, hiển thị lỗi/trạng thái thực · **Bắt đầu:** từ B03/B05 có public shop/product APIs, song song F02; booking/sale theo BE corresponding endpoint.

### A. Luồng nghiệp vụ / phạm vi

Khách vào một storefront theo slug, có hai hành trình khác nhau: **Thuê** (ngày nhận/trả, hold/duyệt, ký quỹ) và **Mua** (cart, checkout, nhận hàng, payment verification).

UI phải nói rõ `chờ duyệt`, `đang giữ`, `chờ xác minh chuyển khoản` và `đã xác nhận`. Preview khả dụng/giá không đảm bảo vẫn giữ được QR hoặc stock đến khi transaction commit.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** central error codes/problem details; Clock, Money, CorrelationId; infrastructure/test fixtures.
- **Bất biến bắt buộc:** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.
- **Điều kiện kết thúc phase:** Khách hoàn thành thuê và mua hàng qua FE, không có giá/tồn giả

### Phối hợp BE ↔ FE theo vertical slice

Có thể làm storefront shell/catalog ngay sau B03/B05 (song song F02); booking sau B07/B08, sales sau B11; SEO prerender chỉ cho trang công khai, không prerender dữ liệu riêng.

### C. Hướng dẫn từng task

### `F03-01` — Public shop shell và branding

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `storefront` · **Phụ thuộc:** `B03-01` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mỗi shop có storefront `/shop/{slug}` riêng, không có marketplace chung trên pilot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/storefront/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/storefront/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** /shop/:slug public only, responsive shop logo/contact/footer.
2. Shop branding header/nav/footer, shop suspended/404 behavior, canonical path, API shop resolver, mobile layout.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Truy cập shop A không trưng logo/catalog shop B; anonymous mở được catalog.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Truy cập shop A không trưng logo/catalog shop B; anonymous mở được catalog

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Wrong slug 404 branded, no shared marketplace.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-02` — Product browsing/search

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `storefront` · **Phụ thuộc:** `B05-07` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách xem sản phẩm cho thuê và bán, nên cần phân loại rõ từng mục tiêu.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/sale-checkout/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/sale-checkout/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Category, size, color, sale/rental options, pagination.
2. Category/search/filter rent/sale, responsive cards, status badges, paging/load states.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Sản phẩm chỉ bán không hiện 'thuê'; draft không hiển thị public.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Sản phẩm chỉ bán không hiện 'thuê'; draft không hiển thị public

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Public only published items.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-03` — Product detail + size guide

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `storefront` · **Phụ thuộc:** `B05-07` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Chọn size/màu từ variant cùng hướng dẫn số đo để giảm đặt nhầm.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/storefront/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/storefront/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Photos, variants, prices, QR availability abstracted.
2. Product gallery, variant options, size chart, pricing explanation, stock/rental indicator, warnings.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Size không còn hàng hiển thị đúng thời điểm; không suy ra AI size recommendation khi chưa triển khai.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Size không còn hàng hiển thị đúng thời điểm; không suy ra AI size recommendation khi chưa triển khai

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Khách không xem QR nội bộ/PII.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-04` — Rental availability date picker

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `storefront` · **Phụ thuộc:** `B07-05` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Thuê trang phục phụ thuộc lịch nhận/trả thực và buffer, không phải ngày sự kiện duy nhất.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/rental-booking/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/rental-booking/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Start/end, quote, buffer conditions, reasons unavailable.
2. Date/time picker event/pickup/due with timezone, call availability API, show unavailable and quote changes.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Người dùng đổi pickup thì availability và quote mới; 409 hold race có lối chọn lại.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Người dùng đổi pickup thì availability và quote mới; 409 hold race có lối chọn lại

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Unavailable selection cannot proceed.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-05` — Rental booking checkout request

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `storefront` · **Phụ thuộc:** `B08-13` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách tạo rental request và có thể vào hold hoặc chờ nhân viên duyệt tùy policy.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/rental-booking/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/rental-booking/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer/contact, policy agreement, payment instructions, create order.
2. Review items/dates/price/deposit snapshot, submit idempotent, display HELD expiry vs PENDING_REVIEW and payment instructions.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Không trình bày PENDING_REVIEW là confirmed; double-submit không tạo 2 đơn.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Không trình bày PENDING_REVIEW là confirmed; double-submit không tạo 2 đơn

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Customer receives correct pending/hold status.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-06` — Rental order status/profile

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `storefront` · **Phụ thuộc:** `B08-14` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách cần xem tình trạng đơn, tiền còn phải trả, thời gian giao/nhận và trả từng QR.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/rental-booking/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/rental-booking/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** My rentals, future/overdue, partial return status, confirm state.
2. Rental order history/detail, timeline, amendments allowed, partial returns, customer-safe financial breakdown.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Khách thấy trả 8/10 còn 2, không xem thông tin nhân viên nội bộ hoặc khách khác.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Khách thấy trả 8/10 còn 2, không xem thông tin nhân viên nội bộ hoặc khách khác

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Tenant/owner data safe.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-07` — Storefront shopping cart

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `storefront` · **Phụ thuộc:** `B11-04` · **Test IDs:** S01

**1) Bối cảnh và mục tiêu nghiệp vụ**

Cart sale khác rental booking; mục trong giỏ không được hiểu đã giữ hàng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/sale-checkout/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/sale-checkout/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Add/remove qty, live availability, save cart policy, stock feedback.
2. Persistent guest/account cart per policy, adjust qty/remove, shop isolation, show availability and estimated total.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Giỏ lâu ngày có giá stale được tính lại lúc checkout; bỏ giỏ không trừ stock.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Giỏ lâu ngày có giá stale được tính lại lúc checkout; bỏ giỏ không trừ stock
- **Đối chiếu regression:** S01 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Qty invalid/stock exhausted visible.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-08` — Sale checkout page

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `storefront` · **Phụ thuộc:** `B11-09` · **Test IDs:** S03

**1) Bối cảnh và mục tiêu nghiệp vụ**

Checkout sale cần địa chỉ, phương thức nhận, thanh toán manual, review giá server và trạng thái đơn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/pages/storefront/SaleCheckoutPage.tsx` | Form thông tin, nhận shop/giao nội thành, địa chỉ/phí, payment instructions, submit một lần. |
| `frontend/src/features/sale-checkout/{api,hooks,schemas,components}/` | Zod validation, useCheckoutMutation, CartSummary, AddressForm, PaymentMethodSelector. |
| `frontend/src/features/sale-checkout/__tests__/SaleCheckout.test.tsx` | Loading/error/conflict/expired/duplicate click và checkout thành công; số tiền lấy từ BE. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Shipping/pickup, contact, total snapshot and submit idempotency.
2. Forms address/recipient/fulfilment, price confirmation, submit idempotency, show payment pending and order code.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Nhấn 2 lần chỉ hiển thị 1 order; hàng vừa hết 409 phải hướng dẫn sửa giỏ.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Nhấn 2 lần chỉ hiển thị 1 order; hàng vừa hết 409 phải hướng dẫn sửa giỏ
- **Đối chiếu regression:** S03 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Double click creates exactly one sale order.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-09` — Sale order confirmation/tracking

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `storefront` · **Phụ thuộc:** `B11-15` · **Test IDs:** S07

**1) Bối cảnh và mục tiêu nghiệp vụ**

Sau đặt mua, khách biết đã nhận tiền hay chưa và dự kiến giao/nhận khi nào.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/sale-checkout/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/sale-checkout/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Payment instruction, status pending/paid, tracking, history.
2. Confirmation page status PENDING_PAYMENT/PAID/PREPARING/SHIPPED etc from backend, order lookup secure.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Ảnh chuyển khoản không tự hiện PAID; trạng thái chỉ đổi sau verified từ shop.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Ảnh chuyển khoản không tự hiện PAID; trạng thái chỉ đổi sau verified từ shop
- **Đối chiếu regression:** S07 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No false paid label before verify.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-10` — Sale returns and cancellation request

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `storefront` · **Phụ thuộc:** `B11-14` · **Test IDs:** S05

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách yêu cầu hủy/đổi trả theo chính sách sale riêng, không mặc nhiên được hoàn tiền ngay.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/sale-checkout/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/sale-checkout/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Show order return policy and allowed actions.
2. Show cancellation eligibility, return request form/proof, policy snapshot, refund pending/verified timeline.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Đơn đã giao không có nút 'hủy như chưa giao'; refund pending không thành completed.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Đơn đã giao không có nút 'hủy như chưa giao'; refund pending không thành completed
- **Đối chiếu regression:** S05 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Cancellation consistent with stock release.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-11` — Fitting appointment flow

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `storefront` · **Phụ thuộc:** `B09-13` · **Test IDs:** T13

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách có thể đặt lịch thử theo slot capacity mà không khóa bộ đồ dự kiến thuê.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/rental-booking/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/rental-booking/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Slot calendar (mặc định 30p), capacity, đặt lịch nhanh bằng Tên + SĐT không bắt buộc đăng nhập (tự điền nếu đã login — 6A), cancel/reschedule; no rental hold.
2. Browse available fitting slots, quick booking/cancel/reschedule, choose garment for reference, display capacity constraints and rate-limit error gracefully.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Slot vừa đầy trả 409 và UI refresh; không tạo rental hold từ lịch thử.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Slot vừa đầy trả 409 và UI refresh; không tạo rental hold từ lịch thử
- **Đối chiếu regression:** T13 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 3 attempts on 2-seat slot handled.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-12` — Waitlist subscribe/unsubscribe

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `storefront` · **Phụ thuộc:** `B12-06` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Hết đồ khách đăng chờ để nhận tin, không phải giữ trước bộ đồ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/storefront/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/storefront/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Notify when variant likely available, clear no guarantee.
2. Waitlist form date/variant/contact consent, unsubscribe and notice 'không bảo đảm còn hàng'.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Đăng waitlist không cho thuê trước; trùng entry bị dedupe/hiển thị trạng thái rõ.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Đăng waitlist không cho thuê trước; trùng entry bị dedupe/hiển thị trạng thái rõ

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No auto-reservation or hidden hold.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-13` — Customer profile/session privacy

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `storefront` · **Phụ thuộc:** `B02-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Customer login có thể dùng trên nhiều shop nhưng phải không chia sẻ nhầm hồ sơ/số đo nhạy cảm.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/storefront/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/storefront/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Login, profile, address, session management.
2. Profile editor, sessions/logout, contact privacy, consent UI if needed, secure order ownership for guest.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Customer A không mở URL đơn B; logout xóa private caches và hiển thị public shell.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Customer A không mở URL đơn B; logout xóa private caches và hiển thị public shell

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Owner-only pages behind auth.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-14` — SEO/performance baseline + accessibility

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `storefront` · **Phụ thuộc:** `F01-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách Việt dùng mobile nhiều; storefront phải tải nhanh và truy cập cơ bản được bằng bàn phím.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/storefront/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/storefront/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Metadata per shop, optimized images, form labels, 3G/mobile baseline.
2. Meta title/canonical by slug, semantic headings, image optimization, core web vitals baseline, responsive a11y.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- Ảnh không làm vỡ mobile; sản phẩm và đặt mua dùng keyboard; SEO không index private order.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Ảnh không làm vỡ mobile; sản phẩm và đặt mua dùng keyboard; SEO không index private order

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Lighthouse/a11y baseline documented.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F03-15` — Storefront FE integration tests

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `storefront` · **Phụ thuộc:** `B12-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Luồng FE được kiểm thử bằng local PostgreSQL/API thật ngay khi API tương ứng sẵn sàng; MSW chỉ dùng cho component test. Staging E2E và G2/G3 dùng để khóa chất lượng trước pilot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f03-15.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Mock + staging API rental and sale critical flows.
2. E2E customer storefront rent hold, sale cart checkout, fitting/waitlist, session refresh and 409 conflicts.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không tính giá/availability cuối cùng trên client; phải lấy từ backend, xử lý stale quote, conflict, expired hold.

**5) Edge cases / xử lý lỗi**

- S03/S07/S10 journey FE đúng; reload/resend không tạo duplicate order.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** S03/S07/S10 journey FE đúng; reload/resend không tạo duplicate order

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** E2E path customer → staff handoff prepared.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint F2, C1–C5; user 4.C checkout; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="f04"></a>
## F04 — Platform Admin console

**Stage:** FRONTEND · **Mục tiêu:** SystemAdmin scope tách tenant data; trạng thái shop/plan/invoice có audit · **Bắt đầu:** sau F01 shell và B03 platform auth; song song F02/F03.

### A. Luồng nghiệp vụ / phạm vi

Platform Admin quản trị shop, subscription, invoice và health hệ thống, không phải nhân viên của các shop.

Tài khoản admin không tự xem dữ liệu riêng/ảnh cá nhân/finance booking chỉ vì có platform role. Các thao tác suspend/upgrade phải có xác nhận và audit.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** central error codes/problem details; Clock, Money, CorrelationId; infrastructure/test fixtures.
- **Bất biến bắt buộc:** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.
- **Điều kiện kết thúc phase:** Admin quản lý tenant, plan, invoice và xem tình trạng cơ bản

### Phối hợp BE ↔ FE theo vertical slice

Platform admin shell sau B03 auth/admin, màn hình plan/report theo B04/B12; không chờ toàn bộ storefront.

### C. Hướng dẫn từng task

### `F04-01` — Admin shell/platform auth

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `platform` · **Phụ thuộc:** `B03-11` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Platform admin là người vận hành SaaS, không phải chủ mọi shop; phạm vi UI/API riêng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/platform/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/platform/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Separate role protected navigation.
2. Admin shell/access check, platform navigation, sessions, access denied and audit link.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- ShopOwner không mở platform console bằng sửa URL; không expose shop customer details.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** ShopOwner không mở platform console bằng sửa URL; không expose shop customer details

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Non-SystemAdmin denied even with URL direct.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F04-02` — Shop discovery/overview

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `platform` · **Phụ thuộc:** `B12-13` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Admin cần tìm shop theo trạng thái trial/plan/quota để hỗ trợ onboarding.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/platform/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/platform/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Search shop status, trial dates, usage and limits.
2. Shop list/detail/filter status/plan, minimal contact, no customer private data.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- Search show correct tenant and subscription; không mở finance riêng của shop.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Search show correct tenant and subscription; không mở finance riêng của shop

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Only platform metadata exposed.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F04-03` — Approve/suspend/reactivate shop

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `platform` · **Phụ thuộc:** `B03-11` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Suspend shop phải hạn chế giao dịch mới, nhưng không làm mất khả năng xử lý nghĩa vụ cũ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/platform/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/platform/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Secure status change, reason and audit.
2. Confirmation dialog with reason, suspend/reactivate action, explain effect on booking/return/refund.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- Shop suspended không tạo booking mới; các thao tác tất toán được phép theo policy.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Shop suspended không tạo booking mới; các thao tác tất toán được phép theo policy

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Suspended shop limited, operational returns continue per policy.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F04-04` — Plan catalog/settings UI

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `platform` · **Phụ thuộc:** `B04-01` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Giá/giới hạn plan cấu hình platform; admin sửa cần tránh tác động lịch sử invoice.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/platform/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/platform/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Manage Starter/Growth trial config/version.
2. Plan catalog create/update/version, quota controls, validation and audit summary.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- Sửa gói đang bán không retroactively sửa invoice đã verified.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Sửa gói đang bán không retroactively sửa invoice đã verified

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Snapshot invoices unaffected by edits.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F04-05` — Subscription view/admin action

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `platform` · **Phụ thuộc:** `B04-08` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Quản lý subscription đổi gói/gia hạn và xem trạng thái đã trả tiền, chưa thu.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/platform/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/platform/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Expired/grace, manual upgrade and quota inspection.
2. Subscription overview, upgrade/renew requests, grace/expiry badges, entitlement recalculation result.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- Gia hạn bị gửi lại không tăng gấp đôi thời hạn; quyền sau expiry cập nhật đúng.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Gia hạn bị gửi lại không tăng gấp đôi thời hạn; quyền sau expiry cập nhật đúng

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Changes safe and permissions checked.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F04-06` — SaaS invoices and manual verify

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `platform` · **Phụ thuộc:** `B04-06` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Tiền SaaS shop trả platform là dòng tiền khác với tiền thuê/mua khách trả shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/platform/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/platform/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Pending/verified invoice screens with audit.
2. SaaS invoice list/detail/manual verify, proof/link, audit actor, avoid raw bank credentials.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- Một invoice verify 2 lần không sinh 2 kỳ subscription; role platform only.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Một invoice verify 2 lần không sinh 2 kỳ subscription; role platform only

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No duplicate payment verification.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F04-07` — System health/event retry summary

**Ưu tiên:** P1 · **Ước lượng gốc:** 5h · **Module:** `platform` · **Phụ thuộc:** `B12-03` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Admin cần biết job outbox hỏng, email chưa gửi và ứng dụng khỏe hay không để hỗ trợ pilot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/platform/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/platform/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Outbox failures and high-level status, no business data mutation.
2. Health summary, failed event queue and safe retry action with idempotency, metrics limited by platform permission.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- Retry event không gửi refund/booking duplicate; UI không lộ SMTP secret.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Retry event không gửi refund/booking duplicate; UI không lộ SMTP secret

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Ops view identifies failed email and safe retry.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F04-08` — Platform access control tests

**Ưu tiên:** P1 · **Ước lượng gốc:** 4h · **Module:** `platform` · **Phụ thuộc:** `B03-12` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Platform permission cần test kỹ vì bị lộ ở đây có thể ảnh hưởng mọi shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f04-08.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Direct URL, API response errors, suspension effects.
2. Route/component tests platform vs shop roles, unauthorized action response, data minimization.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Platform admin tách khỏi shop membership và không mặc định đọc/ghi đơn thuê/tiền của cửa hàng.

**5) Edge cases / xử lý lỗi**

- Staff/Owner không xem trang Admin; platform không tự xem ảnh khách AI.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Staff/Owner không xem trang Admin; platform không tự xem ảnh khách AI

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Admin tests pass and PII not leaked.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint SystemAdmin, F3; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="f05"></a>
## F05 — Integration, accessibility và UAT rehearsal

**Stage:** FRONTEND · **Mục tiêu:** End-to-end, responsive/a11y, retries, auth regression và release candidate · **Bắt đầu:** E2E nhỏ mỗi slice; phần full F05 staging UAT khi tất cả feature core tương ứng sẵn.

### A. Luồng nghiệp vụ / phạm vi

Sau khi nối FE và BE trên staging, chạy E2E trên trình duyệt thật. Không dùng mock API để kết luận checkout/hoàn ký quỹ đúng nghiệp vụ.

Kiểm tra mobile camera/fallback QR, 2 shop, 4 role, lỗi mạng và double submit trước khi gắn tag frontend release candidate.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** central error codes/problem details; Clock, Money, CorrelationId; infrastructure/test fixtures.
- **Bất biến bắt buộc:** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.
- **Điều kiện kết thúc phase:** P0/P1 UX pass, no blocking bugs, demo script owner/customer/admin complete

### Phối hợp BE ↔ FE theo vertical slice

E2E từng feature slice thực hiện trong lúc development; F05 là regression/staging/UAT toàn bộ trước release, không phải lần đầu test FE.

### C. Hướng dẫn từng task

### `F05-01` — Staging environment wiring

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `quality` · **Phụ thuộc:** `F01-12` · **Test IDs:** T17;T23

**1) Bối cảnh và mục tiêu nghiệp vụ**

Để kiểm thử toàn luồng cần một staging giống production về origin, cookie và routing.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/qa/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/qa/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Origin same domain proxy /v1, cookies HttpOnly/SameSite/Lax.
2. Wire frontend /v1 proxy, staging env vars, HTTPS test domain if possible, seed data and build artefacts.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- Access token refresh cookie hoạt động same-origin; không dùng prod DB/secrets ở staging.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Access token refresh cookie hoạt động same-origin; không dùng prod DB/secrets ở staging
- **Đối chiếu regression:** T17, T23 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Login refresh valid on actual browser.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-02` — Critical e2e rental

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `quality` · **Phụ thuộc:** `B09-18` · **Test IDs:** T01;T07;T09

**1) Bối cảnh và mục tiêu nghiệp vụ**

Bài test thuê trọng tâm phải chứng minh khách đặt được và shop xử lý trả/hoàn không cần sửa DB tay.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f05-02.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer booking → shop confirms → QR pickup → partial return → deposit refund.
2. Browser E2E shop onboarding/catalog/QR→customer hold→staff confirm→handover→partial return→refund.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- Sau flow order completed, allocations/ledger khớp; bug blocking được tạo issue.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Sau flow order completed, allocations/ledger khớp; bug blocking được tạo issue
- **Đối chiếu regression:** T01, T07, T09 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Complete flow with evidence.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-03` — Critical e2e sales

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `quality` · **Phụ thuộc:** `B11-18` · **Test IDs:** S01-S10

**1) Bối cảnh và mục tiêu nghiệp vụ**

Bài test bán hàng phải qua giỏ, checkout, xác minh tiền, giao và hoàn/hủy.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f05-03.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Cart → checkout → payment verify → fulfil → cancel/return/refund.
2. Browser E2E cart→checkout→pending→staff verify→fulfilment→return/refund plus out-of-stock alternative.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- S01/S03/S07/S08 logic reflected UI; không oversell hoặc paid giả.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** S01/S03/S07/S08 logic reflected UI; không oversell hoặc paid giả
- **Đối chiếu regression:** S01-S10 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Inventory and payment match database.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-04` — Cross tenant browser UAT

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `quality` · **Phụ thuộc:** `B03-12` · **Test IDs:** T04

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mỗi shop có URL riêng; trình duyệt không được leak cache shop A khi chuyển B.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f05-04.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Owner of A cannot navigate B shop private areas.
2. UAT browser 2 shop, direct URL and network requests, storage/cache after switch, user ownership tests.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- ID guessing không lộ order/contact shop B; public slug không bypass private API.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** ID guessing không lộ order/contact shop B; public slug không bypass private API
- **Đối chiếu regression:** T04 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Front and API both deny access.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-05` — Permission regression UAT

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `quality` · **Phụ thuộc:** `B03-12` · **Test IDs:** T22

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ẩn nút chưa đủ: cần test role change giữa phiên và 403 trên mutation.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f05-05.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Staff tries refund, admin tries shop records, switch membership.
2. Run owner/manager/staff/customer/admin route+button+API rejection, membership disabled and refresh.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- Bị revoke permission mid-session: UI cập nhật và BE 403 ngay, không thao tác lén.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Bị revoke permission mid-session: UI cập nhật và BE 403 ngay, không thao tác lén
- **Đối chiếu regression:** T22 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No false privilege from hidden buttons.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-06` — Mobile QR/scan fallback validation

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `quality` · **Phụ thuộc:** `B09-04` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Staff pilot có thể dùng máy Android/iPhone không cấp quyền camera, mạng chập chờn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/qa/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/qa/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Android/iOS typical sizes, camera permission fail and manual entry.
2. Test camera permission granted/denied, manual QR, small screen, low light, offline notice (không ghi nhận offline giả).
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- Quét sai QR có feedback; camera lỗi vẫn nhập mã bằng tay; không mất batch đã lưu server.
- Nếu task có API có xác thực: kiểm 401/403/404/409 đúng trường hợp; request bị từ chối không tạo side effect và không rò dữ liệu shop khác.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Quét sai QR có feedback; camera lỗi vẫn nhập mã bằng tay; không mất batch đã lưu server

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Staff can process return with no camera.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-07` — Failure injection tests

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `quality` · **Phụ thuộc:** `B12-15` · **Test IDs:** T15;T19

**1) Bối cảnh và mục tiêu nghiệp vụ**

Cần biết hệ thống khi email server/DB object storage lỗi xử lý thế nào mà không sai nghiệp vụ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/tests/f05-07.spec.ts` | Browser/component test script với fixtures thật/mock phù hợp và expected assertions. |
| `docs/qa/` | Checklist test trình duyệt, mobile/a11y và evidence khi pass/fail. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Network offline, stale token, concurrent refresh, no internet SMTP.
2. Fault injection SMTP timeout, API 500, network loss after submit, double-click, expired session, DB conflict.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- Retry sau timeout không tạo đơn hay refund kép; khách hiểu trạng thái chưa rõ mà không gửi bừa.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Retry sau timeout không tạo đơn hay refund kép; khách hiểu trạng thái chưa rõ mà không gửi bừa
- **Đối chiếu regression:** T15, T19 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Helpful UX and no duplicate side effects.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-08` — Keyboard/accessibility pass

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `quality` · **Phụ thuộc:** `F03-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Accessibility không phải trang trí: shop staff thao tác bằng bàn phím trong lúc bận.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/qa/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/qa/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Focus trapping, landmarks, error labels and contrast.
2. Audit labels, focus traps, aria errors, keyboard navigation, color contrast and mobile click targets.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- Dialog đóng/mở quản lý focus; form lỗi đọc được bởi screen reader cơ bản.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Dialog đóng/mở quản lý focus; form lỗi đọc được bởi screen reader cơ bản

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Checkout and payment forms keyboard navigable.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-09` — Data validation and usability review

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `quality` · **Phụ thuộc:** `F03-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Dữ liệu sản phẩm và tiền thử nghiệm cần đọc được bằng tiếng Việt tự nhiên, không hiển thị enum kỹ thuật.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/qa/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/qa/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Vietnamese labels, date/time, VND, search/sort, destructive confirmation.
2. Review realistic shop names/products/QR, locale date/money, form messages, empty/loading/permission error, feedback walkthrough.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- Staff pilot tự hiểu quy trình nhập QR, chốt đơn và hoàn tiền mà không cần dev đứng cạnh mỗi click.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** Staff pilot tự hiểu quy trình nhập QR, chốt đơn và hoàn tiền mà không cần dev đứng cạnh mỗi click

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 1 mock shop uses flows without instruction.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

### `F05-10` — Release candidate freeze

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `quality` · **Phụ thuộc:** `B13-15` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ứng dụng FE phải không còn bug chặn khách/nhân viên và đủ tài liệu để lên VPS.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `frontend/src/features/qa/components/` | UI component theo feature, props/type chuẩn, tất cả states loading/error/empty/success. |
| `frontend/src/features/qa/{api,hooks,schemas}/` | Typed API calls/hook TanStack Query và Zod validation nếu có form. |
| `frontend/src/pages/` hoặc `frontend/src/app/router/` | Trang/route/layout và permission guard nếu task ảnh hưởng điều hướng. |

**3) Input / output / contract phải xác định**

- **Input/props:** dữ liệu lấy từ typed API hoặc form schema; định nghĩa optional/required, loading, stale và error.
- **Output/UI:** thay đổi hình thức hiển thị và mutation payload đúng contract; không tự quyết giá/tồn/quyền ở browser.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Bugs triage and branch tagging, backlog postpilot separated.
2. Collect E2E evidence, bug severity, browser matrix, screenshot responsive, release tag and approved scope.
3. Ánh xạ trạng thái thật từ API thành loading/empty/error/success UI; không tự quyết quyền, tiền, slot hay tồn bằng state phía trình duyệt; xử lý 401/403/409 khi thích hợp.
4. **Quy tắc phase (khi liên quan):** Không thay UAT bằng ảnh demo; browser test phải có API/test data thật và log kết quả.

**5) Edge cases / xử lý lỗi**

- G3 pass only if all 3 surfaces work and no open P0 blocking issues; frozen candidate deployable.

**6) Kịch bản kiểm thử / expected result**

- **Given** người dùng đúng vai trò, API trả dữ liệu hợp lệ; **When** mở màn hình/thao tác; **Then** UI hiển thị và request đúng contract.
- **Given** API loading/error/401/403/409 hoặc mạng ngắt; **When** tương tác; **Then** không mất dữ liệu sai, có thông báo/khôi phục và không double-submit.
- **Case bắt buộc riêng của task:** G3 pass only if all 3 surfaces work and no open P0 blocking issues; frozen candidate deployable

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No P0/P1 critical known defect.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit component/route; ảnh hoặc Playwright report; request/response trace; a11y khi cần. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint test T01–T24 + storefront checkout mới; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="r01"></a>
## R01 — Production infrastructure, security và deployment

**Stage:** RELEASE · **Mục tiêu:** VPS/Compose/Nginx/TLS/backup/restore/secrets/monitoring/runbook · **Phase trước:** F05.

### A. Luồng nghiệp vụ / phạm vi

Triển khai VPS với Nginx HTTPS cùng origin cho SPA và `/v1`, PostgreSQL nằm mạng private, Docker Compose, backup nằm ngoài VPS.

Điều kiện production gồm restore thành công, secrets an toàn, lỗi và anomaly có cảnh báo, rollback thử được, manual finance reconciliation không bị mất log.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** return_batches; return_batch_items; alteration_requests; fitting_appointments; delivery_tasks; operational_conflicts.
- **Bất biến bắt buộc:** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.
- **Điều kiện kết thúc phase:** HTTPS deployment stable, backup restore tested, rollback drill completed

### Phối hợp BE ↔ FE theo vertical slice

Có thể chuẩn bị Docker/Nginx/staging/backup sớm khi FE/BE hoạt động; chỉ production release sau G2/G3/security/data gates; VPS 300–600k VND/tháng + extra costs xác minh.

### C. Hướng dẫn từng task

### `R01-01` — Chọn VPS/chi phí/hạ tầng

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Solo SaaS không cần hạ tầng phức tạp nhưng cần đủ RAM/SSD/backup để không mất dữ liệu shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-01.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Size VM based on benchmark, domain purchase/ownership, cost ceiling decision.
2. Choose low-cost VPS specs, provider/region, domain, storage, email service, offsite backup estimate, monthly budget and scale trigger.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Tính được tiền duy trì khi có 2 shop, có phương án restore/recover khi VPS mất.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Tính được tiền duy trì khi có 2 shop, có phương án restore/recover khi VPS mất

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Cost sheet và infra spec documented.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-02` — Hardening VPS OS/network

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

VPS public phải giới hạn bề mặt tấn công, nhất là database PostgreSQL và SSH.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-02.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** SSH keys, non-root, firewall UFW only 22/80/443, patched OS.
2. Create nonroot sudo, SSH keys no password, ufw 22/80/443, fail2ban/security updates, disable public DB port.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- External scan chỉ thấy port cần thiết; không thể SSH password default; có access recovery plan.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** External scan chỉ thấy port cần thiết; không thể SSH password default; có access recovery plan

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** SSH password login disabled, firewall verified.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-03` — Docker multi-stage builds

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Build ứng dụng Java/React dạng reproducible images, không phụ thuộc máy Windows dev.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-03.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** backend Java image, frontend static build, healthcheck.
2. Multi-stage Dockerfiles Maven→JRE slim and Vite→static, .dockerignore, digest/tag convention, nonroot runtime.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Image rebuild clean với tag version, không chứa .env/.git/credentials, start via Compose.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Image rebuild clean với tag version, không chứa .env/.git/credentials, start via Compose

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Reproducible immutable images tagged by version.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-04` — Compose production networking

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Backend, PostgreSQL, reverse proxy và worker cần cùng network private nhưng không để DB lộ internet.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-04.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Postgres internal only, volumes, app, reverse proxy and worker strategy.
2. Compose named networks/volumes, healthchecks, restart policy, dependency checks, worker if used, env_file secrets permission.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- DB 5432 chỉ local compose; restart containers không mất data; service health visible.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** DB 5432 chỉ local compose; restart containers không mất data; service health visible

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** DB cannot access public network.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-05` — Nginx path routing

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Một origin phục vụ `/shop/{slug}`, `/dashboard`, `/admin` và `/v1`, điều kiện quan trọng cho refresh cookie.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-05.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** /shop/:slug /dashboard /platform static; /v1 proxy, headers.
2. Nginx SPA history fallback, `/v1` reverse_proxy, upload limits, timeout, forwarded headers, static cache; avoid shadowing API routes.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Deep-link `/shop/demo/product/x` reload được; `/v1` không trả HTML SPA.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Deep-link `/shop/demo/product/x` reload được; `/v1` không trả HTML SPA

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** SPA deep links, API routes same origin.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-06` — Domain DNS & HTTPS Certbot

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Người dùng thật phải dùng HTTPS cho cookie Secure, tài khoản và tiền giao dịch.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-06.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Domain points server, TLS valid & renewal tested.
2. DNS A/AAAA, Let's Encrypt Certbot/ACME renewal, TLS redirect, HSTS policy, monitor expiration.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- HTTPS valid, cookie refresh secure, auto-renew test pass; HTTP redirects to HTTPS.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** HTTPS valid, cookie refresh secure, auto-renew test pass; HTTP redirects to HTTPS

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Browser secure HTTPS, http redirects.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-07` — Production secret handling

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

JWT signing key, DB password, SMTP secret không được hardcode hoặc print trong deploy logs.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-07.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Env secret values outside repo, least privilege DB, credential rotation plan.
2. Manage env/secrets least privilege, server file permissions, separate staging/prod, rotation checklist and sample env docs.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Git scan không có secret, leaked test token cannot work in prod; rotation dry run documented.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Git scan không có secret, leaked test token cannot work in prod; rotation dry run documented

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No secrets in logs/CI/artifacts.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-08` — Migrations in deploy pipeline

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Flyway thay đổi cấu trúc tiền/booking sai có thể làm dừng shop đang hoạt động.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-08.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Backup-before-migration, health checks, release lock and rollback docs.
2. Deploy sequence backup→validate migrations→apply→health check, safe additive schemas, rollback/forward-fix plan.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Broken migration leaves app safe and no silent data loss; previous version restore strategy tested.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Broken migration leaves app safe and no silent data loss; previous version restore strategy tested

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Clean and upgrade migrations tested on staging.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-09` — CI/CD deploy from GitHub Actions

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Mỗi merge vào main không được làm production hỏng; deploy cần kiểm soát và có rollback.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-09.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** build/test, image publish, SSH/runner deploy with protected env.
2. GitHub Actions test/build/tag/push, SSH pull/deploy with manual approval if needed, health/smoke, rollback to previous image.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- CI fail không deploy; health fail giữ/khôi phục release cũ, log deploy preserved.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** CI fail không deploy; health fail giữ/khôi phục release cũ, log deploy preserved

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Tagged version deploy with approval.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-10` — Database backup & restore rehearsal

**Ưu tiên:** P0 · **Ước lượng gốc:** 7h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Dữ liệu shop mất đồng nghĩa mất đơn, QR, ký quỹ và lịch; backup phải restore thật, không chỉ tạo file.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/scripts/backup-postgres.sh` | Backup PostgreSQL theo lịch, encrypt, ghi checksum, upload offsite và thông báo lỗi. |
| `infra/scripts/restore-postgres.sh` | Restore trên staging/DB tạm, kiểm tables/counts và tiền/stock đối chiếu. |
| `docs/runbooks/backup-restore.md` | Retention, RPO/RTO mục tiêu thẩm định, người chịu trách nhiệm, bản log diễn tập. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Nightly encrypted PostgreSQL backup external location, retention policy.
2. Nightly PostgreSQL logical dump or volume strategy, encrypted offsite rotation, retention, test restore to staging and checksums.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Có bản backup hợp lệ ngoài VPS; restore sample booking/payment/stock và query successful.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Có bản backup hợp lệ ngoài VPS; restore sample booking/payment/stock và query successful

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Restore into fresh DB measured and verified.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-11` — Object storage backup & retention

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ảnh biên bản giao trả và ảnh sản phẩm cũng là dữ liệu có ích khi cần dispute/reconciliation.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-11.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Product images and evidence, access policy, retention schedule.
2. Choose object storage, lifecycle, private access, backup/versioning for relevant assets, orphan cleanup and restore test.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Ảnh proof private khôi phục được cùng record DB; link expired không public mãi.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Ảnh proof private khôi phục được cùng record DB; link expired không public mãi

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Restore sample assets and tenant boundaries.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-12` — Monitoring/alerts and structured logs

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Solo developer cần cảnh báo sớm khi site down, backup fail, SMTP backlog hay refund anomaly.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-12.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Uptime, 5xx, disk, backup fail, slow DB, outbox failures, anomalies.
2. Prometheus/health checks/simple uptime/structured log, alert destination, monitor disk/RAM/DB/queue/error rates.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Giả lập service down hoặc backup fail có alert; logs đủ request ID để điều tra.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Giả lập service down hoặc backup fail có alert; logs đủ request ID để điều tra

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Alert to owner on staging drill.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-13` — Rate limit/CORS/CSRF production check

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** T17-T24

**1) Bối cảnh và mục tiêu nghiệp vụ**

Production origin/domain khác local dễ sinh lỗi CORS/CSRF/cookie; thử trước khi nhận shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-13.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Verify same origin cookie, headers, brute force, HTTPS.
2. Verify trusted proxy, allowed Origin, SameSite/Path, Secure cookie, login throttle and API rate limit, HTTPS-only config.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- POST refresh từ origin giả bị 403; legit browser login/refresh/logout pass end-to-end.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** POST refresh từ origin giả bị 403; legit browser login/refresh/logout pass end-to-end
- **Đối chiếu regression:** T17-T24 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Security smoke auth T17–T24 over prod-like setup.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-14` — Operational runbooks

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khi đêm có lỗi, phải biết cách restart, rollback và vô hiệu hóa tính năng gây hại mà không cần nhớ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-14.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Deploy/rollback/rotate secret/restore/incident/refund investigation.
2. Runbooks deploy/rollback, DB restore, payment reconciliation, QR conflict triage, incident contacts, severity priorities.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Người làm theo runbook xử lý một giả lập outage và truy xuất evidence đúng.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Người làm theo runbook xử lý một giả lập outage và truy xuất evidence đúng

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Procedures tested end-to-end.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-15` — Data privacy/documentation legal check

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Dữ liệu khách, số đo và ảnh riêng cần có công bố, chính sách lưu/xóa và phân quyền trước pilot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-15.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Consent, privacy notice, data deletion/export requests, Vietnam pilot requirements review.
2. Check privacy notice/terms, consent where appropriate, data retention/deletion, access controls and vendor agreements; get legal review where required.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- Không để ảnh riêng trong public bucket; chính sách thu thập/thời hạn lưu nêu minh bạch.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Không để ảnh riêng trong public bucket; chính sách thu thập/thời hạn lưu nêu minh bạch

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Public policies drafted, unresolved legal questions flagged not asserted complete.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R01-16` — Production release smoke

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `F05-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Go-live không phải `docker compose up` là xong: phải chứng minh người dùng đi hết một flow và restore sẵn sàng.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R01-16.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Sample tenant booking sale refund notification; no real money data polluted.
2. Release smoke check HTTPS/auth, 2 shop isolation, product, hold QR, sale checkout, payment/refund safe, backup restore evidence.
3. **Quy tắc phase (khi liên quan):** HTTPS-only, secrets ngoài repo, restore diễn tập và rollback có runbook; production không expose PostgreSQL public.

**5) Edge cases / xử lý lỗi**

- G4 pass, no P0 bugs, monitoring and rollback works, production smoke artifact archived.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** G4 pass, no P0 bugs, monitoring and rollback works, production smoke artifact archived

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Smoke checklist pass, config backups verified.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint §9.2; user VPS Docker Compose Nginx; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="r02"></a>
## R02 — Pilot 1–2 shop, feedback và launch acceptance

**Stage:** RELEASE · **Mục tiêu:** Đào tạo shop, đối soát, kiểm tra tình huống thực, nghiệm thu và kế hoạch vận hành · **Phase trước:** R01.

### A. Luồng nghiệp vụ / phạm vi

Pilot thật là khi nhân viên tự nhập mẫu/QR, khách mua và thuê, shop nhận trả và đối soát; không chỉ lúc dev trình chiếu.

Lập biên bản với 1–2 shop, bảo vệ tiền thật và dữ liệu thật. Nếu phát hiện lệch tồn/ledger, dừng mở rộng và sửa trước khi kết luận thành công.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** return_batches; return_batch_items; alteration_requests; fitting_appointments; delivery_tasks; operational_conflicts.
- **Bất biến bắt buộc:** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.
- **Điều kiện kết thúc phase:** 1–2 shop dùng được và xác nhận quy trình, open issues có owner/severity

### Phối hợp BE ↔ FE theo vertical slice

Pilot không khóa ngày; chỉ khi G4, xác minh shop, đối soát dòng tiền, backup restore đã thử, privacy được đánh giá.

### C. Hướng dẫn từng task

### `R02-01` — Soạn pilot agreement & onboarding guide

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Shop pilot cần hiểu rằng đây là bản thử nghiệm và ai chịu trách nhiệm đối soát tiền thật.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-01.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Scope trial, data privacy, support SLA best-effort, feedback/issue channels.
2. Draft scope, pilot timeline, data access, refund/manual verification responsibilities, support hours and escalation path; owner consent.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Shop đồng ý quy trình xử lý sai đơn/sai tiền, có contact hai chiều, không giả định production SLA.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Shop đồng ý quy trình xử lý sai đơn/sai tiền, có contact hai chiều, không giả định production SLA

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Shop pilot hiểu hạn chế và quyền dữ liệu.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-02` — Dữ liệu mẫu rồi dữ liệu thật

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Dữ liệu mẫu có thể giúp demo nhưng không được làm lẫn đơn thật, kho thật và số dư tiền ký quỹ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-02.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Import products, rental QR, sale stock, prices, staff.
2. Create demo sandbox separate; onboard real categories/variants/QR/staff/policies with reconciliation baseline, avoid test payments in live.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Sau import đếm được chính xác QR/tồn bán, mỗi QR dán lên đúng món.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Sau import đếm được chính xác QR/tồn bán, mỗi QR dán lên đúng món

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Data reconciled với hàng vật lý, 2 shops isolated.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-03` — Train owner/staff end-to-end

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Owner và staff cần được hướng dẫn nhận đơn, đối soát khoản thu, quét trả đồ và xử lý hoàn ký quỹ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-03.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Demo tạo order, quét QR, return/incident/refund, sale checkout.
2. Run guided sessions role-based, printed quick-start, practice 1 rental and 1 sale including exception scenario.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Một staff mới tự tạo/đối soát được đơn theo tài liệu mà không cần developer can thiệp DB.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Một staff mới tự tạo/đối soát được đơn theo tài liệu mà không cần developer can thiệp DB

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Staff thao tác được không có developer can thiệp.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-04` — Dry run with real shop scenarios

**Ưu tiên:** P0 · **Ước lượng gốc:** 6h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Dry-run phải mô phỏng cửa hàng bận, hàng hỏng, đổi size, nhiều đơn cùng thời điểm chứ không chỉ happy path.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-04.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Book overlap, return partial, damage conflict, bank transfer reconciliation.
2. Walkthrough with real units/users: hold conflict, partial return, deposit pending, sale out-of-stock and staff workflows.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Không có P0 issue khiến tiền/QR sai; kết quả đối soát của từng tình huống lưu được.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Không có P0 issue khiến tiền/QR sai; kết quả đối soát của từng tình huống lưu được

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Runbook signed, findings tracked.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-05` — Thu feedback tuần 1

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Phản hồi tuần đầu có thể là UX nhầm trạng thái pending với đã paid, không chỉ bug code.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-05.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Ghi quan sát nhầm UI, missing action, support tickets.
2. Collect ticket log by severity/user/impact, usage stats, UX confusion points, prioritized small fixes, daily review.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Mọi phản hồi có owner/decision; bug sai tiền/stock được ưu tiên trước màu sắc UI.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Mọi phản hồi có owner/decision; bug sai tiền/stock được ưu tiên trước màu sắc UI

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Triage into blocking/next iteration.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-06` — Tuning & bugfix release

**Ưu tiên:** P0 · **Ước lượng gốc:** 8h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Pilot liên tục có lỗi cần fix và deploy an toàn mà không thay nghiệp vụ đã chốt bất ngờ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-06.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Fix pilot blockers with regression tests, deploy tagged patch.
2. Triage by P0/P1/P2, create regression tests for each bug, deploy rollback plan, communicate downtime.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Lỗi được tái hiện trước fix; release không làm hỏng booking/ledger/history.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Lỗi được tái hiện trước fix; release không làm hỏng booking/ledger/history

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** P0 bugs=0, critical test suite still green.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-07` — Operational monitoring review

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Monitor tuần đầu để biết shop thật có nghẽn hoặc job nền fail không.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-07.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Backup results, email failures, request errors, p95 measured.
2. Review error logs, hold 409, payment anomalies, slow endpoints, failed outbox, disk space and backup success.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Có báo cáo vận hành theo ngày và hành động khắc phục theo số liệu, không suy đoán SLA.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Có báo cáo vận hành theo ngày và hành động khắc phục theo số liệu, không suy đoán SLA

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Weekly health report, restore verification.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-08` — Reconcile business data sample

**Ưu tiên:** P0 · **Ước lượng gốc:** 5h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Chốt ngày cần đối chiếu số QR đang giao/đã trả, tồn bán, tiền nhận, phí final, ký quỹ khả hoàn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-08.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Compare rent/sale/stock/deposit from shop vs DB & audit.
2. Select sample orders, reconcile physical QR counts and sale_stock with movement, payment verified, refund ledger.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Không có chênh lệch unexplained; nếu có phải mở incident và xử lý trước go/no-go.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Không có chênh lệch unexplained; nếu có phải mở incident và xử lý trước go/no-go

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Zero unreconciled money anomalies at signoff.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-09` — Pilot acceptance & go/no-go

**Ưu tiên:** P0 · **Ước lượng gốc:** 4h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Chỉ tiếp tục mở rộng khi 1–2 shop chạy được workflow và các vấn đề critical đã giải quyết.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-09.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Owner signoff against acceptance checklist and known limitations.
2. Evaluate user acceptance with signed checklist, operational incidents, manual refunds and product fit, go/no-go criteria.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- G5 chỉ pass nếu dữ liệu vật lý/tài chính khớp và không có blocker nguy cơ mất tiền.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** G5 chỉ pass nếu dữ liệu vật lý/tài chính khớp và không có blocker nguy cơ mất tiền

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** GO only if security, finance, booking gates green.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

### `R02-10` — Handover maintenance roadmap

**Ưu tiên:** P0 · **Ước lượng gốc:** 3h · **Module:** `operations` · **Phụ thuộc:** `R01-16` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Sau pilot cần roadmap bảo trì và quy trình hỗ trợ shop, không thể bỏ khi đã demo xong.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `infra/` hoặc `docs/runbooks/` | Scripts/compose/config hoặc SOP theo đúng task, versioned và có dry run. |
| `docs/qa/R02-10.md` | Lệnh kiểm tra, rollback/restore/failure case, evidence và owner. |

**3) Input / output / contract phải xác định**

- **Input/cấu hình:** env/infra có nguồn, scope và quyền truy cập rõ; không copy credentials vào docs.
- **Output:** log/health/monitor hoặc biên bản có thể kiểm chứng và hướng dẫn rollback.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Monthly updates, on-call solo capacity, SaaS pricing experiments recorded.
2. Deliver support runbooks, backup schedule, known issues, next release backlog, cost monitoring and owner handover.
3. **Quy tắc phase (khi liên quan):** Đối soát dữ liệu shop với chứng từ thật; phát hiện sai tiền/stock là blocker trước go/no-go.

**5) Edge cases / xử lý lỗi**

- Có người liên hệ/cách phục hồi và lịch bảo trì, đề xuất phát triển AI dựa trên dữ liệu pilot.

**6) Kịch bản kiểm thử / expected result**

- **Given** môi trường/staging ở trạng thái chuẩn; **When** chạy lệnh/quy trình; **Then** có log và kết quả kiểm chứng được.
- **Given** lỗi giữa chừng hoặc cấu hình sai; **When** retry/rollback; **Then** không mất dữ liệu hay để secret lộ.
- **Case bắt buộc riêng của task:** Có người liên hệ/cách phục hồi và lịch bảo trì, đề xuất phát triển AI dựa trên dữ liệu pilot

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Next 4-week backlog with P2 AI still optional.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit infra/SOP; terminal log/screenshot; rollback/restore rehearsal; người xác nhận. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** User 3.B pilot; Blueprint A4; API hoặc schema đổi phải cập nhật contract/migration.

---

<a id="a01"></a>
## A01 — AI Try-On beta (sau pilot)

**Stage:** POST-LAUNCH · **Mục tiêu:** Consent private photos quota, retention và vendor due diligence sau khi pilot · **Phase trước:** R02.

### A. Luồng nghiệp vụ / phạm vi

AI Try-On bị hoãn tới **sau pilot**, không phải gate BE→FE hoặc điều kiện cho shop thuê/bán.

Nếu làm beta, chỉ khách đã login + consent dùng được; ảnh lưu private và xóa theo retention được xác minh với vendor/pháp lý, quota tính atomically.

### B. Sở hữu dữ liệu và nguyên tắc

- **Entity/table liên quan (logic baseline; đối chiếu SQL trước migration):** ai_try_on_jobs; ai_quota_accounts; ai_photo_assets; ai_consent_records (migration P2 riêng).
- **Bất biến bắt buộc:** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.
- **Điều kiện kết thúc phase:** T16 + AI01–03 pass; private, consent, quota và deletion verified

### Phối hợp BE ↔ FE theo vertical slice

AI Try-On sau pilot, có consent/private retention/quotas, provider và xóa ảnh kiểm thử riêng, không chặn core.

### C. Hướng dẫn từng task

### `A01-01` — AI value hypothesis + provider evaluation

**Ưu tiên:** P2 · **Ước lượng gốc:** 5h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

AI Try-On chỉ có ý nghĩa khi giúp khách chọn size/kiểu, không nên tự giả định tính chính xác hay giá rẻ.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Benchmark provider quality, cost, latency, data residency, rights.
2. Define user outcome/accuracy threshold, shortlist vendors, cost/image/privacy/data-region, consent/legal feasibility and fallback.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Chưa chốt vendor thì không ghi AI cost hoặc retention thành cam kết bắt buộc.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Chưa chốt vendor thì không ghi AI cost hoặc retention thành cam kết bắt buộc

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Vendor approved after privacy/security due diligence.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-02` — AI separate Flyway migrations

**Ưu tiên:** P2 · **Ước lượng gốc:** 5h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ảnh AI và quota nhạy cảm là domain khác, không làm phình schema Core SaaS trước pilot.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** ai_try_on_jobs, quota, consent, photo_assets with tenant references.
2. Create separate Flyway migrations ai_try_on_jobs/consents/photos/quotas and shop/customer scoped FK; state model.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Migrate sau production pilot không phá dữ liệu sale/rental; orphan AI photos có cleanup policy.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Migrate sau production pilot không phá dữ liệu sale/rental; orphan AI photos có cleanup policy

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Migrations feature-flagged independent of core.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-03` — Consent and customer-only authorization

**Ưu tiên:** P2 · **Ước lượng gốc:** 5h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** T16

**1) Bối cảnh và mục tiêu nghiệp vụ**

Blueprint chỉ cho khách đã đăng nhập, đã consent tạo try-on; nhân viên shop không mặc định xem ảnh.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Explicit versioned opt-in, no shop default image access.
2. Consent version/time, scope customer, verify login and quota before job, revoke consent policy.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Customer chưa consent hoặc chưa login bị chặn; Staff không xem ảnh khách riêng.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Customer chưa consent hoặc chưa login bị chặn; Staff không xem ảnh khách riêng
- **Đối chiếu regression:** T16 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Only logged-in consenting customer can submit.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-04` — Private photo upload workflow

**Ưu tiên:** P2 · **Ước lượng gốc:** 6h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** T16

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ảnh cá nhân không được upload vào public bucket hoặc URL không hết hạn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Signed upload, validation, encryption, file size and content policy.
2. Private upload signed URL, mime/size validation, encryption where applicable, ownership check, metadata scrub.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Người dùng B đoán assetId A vẫn 403; ảnh gốc không public.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Người dùng B đoán assetId A vẫn 403; ảnh gốc không public
- **Đối chiếu regression:** T16 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No public access/no cross-user image leak.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-05` — AI job adapter and async worker

**Ưu tiên:** P2 · **Ước lượng gốc:** 7h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Gọi nhà cung cấp AI có thể chậm/thất bại, không được treo request booking hay payment.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Provider adapter, job queued/processing/succeeded/failed, retry budget.
2. Async job queued/running/succeeded/failed, retry policy, callback signature if provided, adapter interface and cost metric.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Vendor timeout không làm sai sale/rental; retry không trừ quota/job fee hai lần.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Vendor timeout không làm sai sale/rental; retry không trừ quota/job fee hai lần

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Stable provider errors do not block booking.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-06` — Atomic shop/customer quotas

**Ưu tiên:** P2 · **Ước lượng gốc:** 5h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Quota theo shop và customer cần tính atomic khi nhiều yêu cầu try-on được bấm đồng thời.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Track limits atomically and meter per vendor call.
2. Lock shop/customer quota accounts, reservation vs consumption and refund failed jobs policy, backpressure/rate limits.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Hai requests cùng quota cuối chỉ một được nhận; không underflow/overcharge.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Hai requests cùng quota cuối chỉ một được nhận; không underflow/overcharge

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** 2 parallel submissions cannot exceed quota.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-07` — Retention and secure deletion

**Ưu tiên:** P2 · **Ước lượng gốc:** 5h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Ảnh gốc và kết quả cần tự động xóa theo retention được xác minh, không giữ vô hạn.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Original <=24h/result <=7d as proposals pending legal/vendor validation.
2. Retention per vendor/legal approval, deletion job both blob and metadata, consent revocation effects, audit tombstone.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Delete request xóa được file và signed access, job chạy lại idempotent; 24h/7d chỉ là default đề xuất.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Delete request xóa được file và signed access, job chạy lại idempotent; 24h/7d chỉ là default đề xuất

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Configurable worker deletes + audit proof.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-08` — Size suggestion & recommendation

> **Scope boundary:** `A01-08` tư vấn size/kiểu dựa trên dữ liệu đo và ngữ cảnh Try-On; không triển khai semantic/hybrid catalog search. Tính năng Smart Outfit Discovery theo câu tiếng Việt là phase `A02` độc lập.

**Ưu tiên:** P2 · **Ước lượng gốc:** 5h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Gợi ý size/kiểu là tham khảo, không thay kết quả đo chính xác hay hứa phù hợp tuyệt đối.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Rules/validated metrics before ML upgrade.
2. Rule-based/product metadata first, AI suggestions with confidence/caveat, allow user override, avoid sensitive assumptions.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- UI/response ghi 'gợi ý', không tự đổi size của rental booking hay ấn định phí.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** UI/response ghi 'gợi ý', không tự đổi size của rental booking hay ấn định phí

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Display advisory only; never auto-change booking.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-09` — Try-on UI after login

**Ưu tiên:** P2 · **Ước lượng gốc:** 6h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

Khách đăng nhập chọn ảnh, xác nhận consent, thấy tiến trình và có thể xóa kết quả.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Upload, consent, progress, private result, deletion request.
2. Upload→consent→job submit→poll/status→view/delete screen with quota/cost notice and fallbacks.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Không login không thấy nút try-on; không hiển thị ảnh B trong lịch sử A.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Không login không thấy nút try-on; không hiển thị ảnh B trong lịch sử A

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** No guest try-on and no public gallery.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-10` — AI privacy/security regression

**Ưu tiên:** P2 · **Ước lượng gốc:** 6h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** T16

**1) Bối cảnh và mục tiêu nghiệp vụ**

T16 chứng minh ngăn rò ảnh khách và quota khi AI hoạt động song song nhiều shop.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** fixture có hai shop, trạng thái boundary và bản ghi tối thiểu để tái hiện.
- **Output:** assertion về response + DB side effects + test log, không chỉ HTTP 200.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Customer A cannot view B asset, revoke consent, quota exhaustion.
2. Security tests A/B photo auth, signed-url expiry, consent revoked, quota concurrency, deletion and fake vendor errors.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- T16 pass: ảnh private, quota không vượt, job bị từ chối khi consent không có.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** T16 pass: ảnh private, quota không vượt, job bị từ chối khi consent không có
- **Đối chiếu regression:** T16 (chỉ ghi Pass sau khi thực sự chạy test phù hợp).

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** T16 pass.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

### `A01-11` — Cost & pilot feedback evaluation

**Ưu tiên:** P2 · **Ước lượng gốc:** 4h · **Module:** `ai` · **Phụ thuộc:** `R02-10` · **Test IDs:** Xem kiểm thử cục bộ

**1) Bối cảnh và mục tiêu nghiệp vụ**

AI có chi phí vận hành mỗi job và chất lượng kết quả biến thiên, cần quyết định beta dựa trên số liệu.

**2) Cần tạo / sửa những thành phần nào?**

| Đầu ra (đường dẫn đề xuất) | Nội dung phải có bên trong |
|---|---|
| `backend/src/main/java/com/dipxinh/ai/` | Provider adapter, usecase và consent/quotas theo chức năng. |
| `backend/src/test/java/com/dipxinh/ai/` | Security/retention/job tests và cost estimate. |

**3) Input / output / contract phải xác định**

- **Input:** trạng thái/record hiện có và policy liên quan; phân biệt trường được cấu hình với dữ liệu lịch sử.
- **Output:** entity/query/side effect sau thao tác, lỗi hợp lệ và audit khi dữ liệu thay đổi.

**4) Việc triển khai và business logic**

1. **Kết quả phải xây:** Cost/job, hallucination/image outcomes and opt-out rate.
2. Measure cost per success, latency, user opt-out, vendor failures, recommendation quality and abuse rate, review feasibility.
3. Kiểm tra yêu cầu privacy, quota và shop/customer ownership; chỉ bật cho khách hợp lệ, không tác động giao dịch thuê/bán đã chạy ổn.
4. **Quy tắc phase (khi liên quan):** Chỉ sau pilot, provider và consent pháp lý thẩm định; photo private, quota và secure deletion.

**5) Edge cases / xử lý lỗi**

- Có go/no-go beta, budget ceiling, fallback nếu vendor downtime; không coi G6 là điều kiện pilot.

**6) Kịch bản kiểm thử / expected result**

- **Given** user có quyền và dữ liệu đủ điều kiện; **When** thực hiện nghiệp vụ; **Then** trả đúng response và DB phản ánh trạng thái mong đợi.
- **Given** sai quyền/shop, dữ liệu không hợp lệ hoặc trạng thái không cho phép; **When** retry hoặc chạy đồng thời; **Then** lỗi ổn định, không ghi dữ liệu nửa chừng.
- **Case bắt buộc riêng của task:** Có go/no-go beta, budget ceiling, fallback nếu vendor downtime; không coi G6 là điều kiện pilot

**7) Definition of Done — trước khi tick trên Excel**

- **Đầu ra kiểm chứng được:** Opt-in beta go/no-go decision recorded.
- **Thực thi:** Các thành phần ở mục 2 đã được triển khai hoặc thay thế tương đương có ghi lý do; các quy tắc mục 4, 5 có tests/tài liệu xác minh; build thành công khi có code.
- **Bằng chứng:** Commit migration/adapter; security/privacy test log; kết quả đo vendor cost/latency. Điền `Evidence`, `Test Status` và giờ thực tế trong Excel; không chốt Done nếu không có bằng chứng chạy.
- **Traceability:** Blueprint G1–G3, AI-01..03; ERD AI migration future; API hoặc schema đổi phải cập nhật contract/migration.

---

## 4. Appendix — những gì không thuộc code backlog

**Pre-development B00**: 29 quyết định gốc (26 A–G + EC1.1, EC2, EC3), extension Sale Checkout, policy parameters, ADR kiến trúc, ERD sơ bộ, screen/API maps và ma trận test. Chúng đã được tách khỏi trạng thái tiến độ code, tham khảo `DipXinh_B00_Starter_v0_1.zip`. Các giá trị ngân sách VPS, lịch pilot và SEO chưa có câu trả lời định lượng/chiến lược cuối cùng thì không tự bịa.

**Giới hạn ngữ nghĩa:** đường dẫn ví dụ `Vxxx__...` là *mẫu tên migration*, không phải file đã được sinh. `src/test/...` là hướng tạo test, không có nghĩa test đã chạy. Các giá trị bên ngoài tài liệu tham khảo phải được kiểm chứng ở thời điểm implementation.

---

<a id="a02"></a>
## A02 — AI Smart Outfit Discovery (P2 optional, sau pilot)

**Stage:** POST-LAUNCH · **Phase trước:** R02 · **Tính chất:** tính năng mở rộng được yêu cầu bổ sung 06/11/2026, chưa triển khai. G7 chỉ đóng khi `A02-10` Verified và `AI04–AI12` Pass. **Không đổi P0/P1**, không sửa V1–V9 và không xóa/tính lại trạng thái 293 task gốc.

### A. Nghiệp vụ và phạm vi

Khách vào `/shop/{slug}` tìm bằng tiếng Việt (ví dụ: "áo dài xanh thuê chụp kỷ yếu 20/11, dưới 700.000đ, size M"). AI trích xuất nhu cầu và xếp hạng sản phẩm đã publish của **đúng shop**. Java Pricing/Booking/Catalog kiểm tra lại giá, công khai và khả dụng theo từng khoảng thuê; chỉ Java có quyền giữ QR/đặt thuê và giá cuối cùng do policy/snapshot quyết định.

**Không thuộc A02:** Try-On ảnh (A01), tư vấn số đo cá nhân (A01-08), tự tạo booking, tự quyết giá/hoàn tiền, tự khai thác dữ liệu riêng tư. Có thể làm POC trước pilot bằng catalog fixtures nhưng **không được chuyển sang trạng thái `Done` hoặc `Verified` của A02** khi chưa đủ dependencies/release gates.

### B. System boundaries

- Frontend: React TS/Vite. Spring Boot Modular Monolith = authoritative gateway, tenant validation, rate limiting, published catalog, availability, pricing and booking.
- Python FastAPI = service nội bộ xử lý intent, retrieval, ranking; vector index chỉ là bản sao public catalog. Java ↔ Python qua service-authenticated HTTP, timeout và keyword fallback; không cần tách thêm Java microservices.
- Event: dùng existing outbox B12 khi thực sự triển khai; hash/version/idempotency cho index rebuild/unpublish/delete. Không cho Python quyền ghi database giao dịch.
- Provider, model, embedding dimension, latency and cost budget chưa được chốt. Contract đầu tiên phải chạy được với deterministic fixture/keyword baseline.
- Bảo mật: shop_id filter ở cả Java và index, Java revalidate candidate IDs, không index ảnh cá nhân/số đo khách, cấm prompt/tool injection thành SQL hoặc hành động tài chính.

### C. Proposed endpoints

| Route | Purpose | Core guard |
|---|---|---|
| `POST /v1/shops/{slug}/ai/outfit-search` | Query/filter/time → verified cards with optional quote/availability | Public shop only if A02 enabled; rate limiting, no bypass to booking |
| `POST /internal/ai/outfit-search` | Normalized structured query + authorized scope → ranked IDs / reasons | Java service identity, internal network, strict shop_id |
| `POST /internal/ai/catalog-index` | Idempotent reindex/upsert/delete published catalog | Worker service only, source hash/version, DLQ/reconciliation policy |

### D. Data/SQL boundary

Candidate table `ai_catalog_index_state` is **proposed only** (`shop_id`, `product_id`, `source_hash`, `index_version`, `status`, `indexed_at`). Migrate in a forward-only `V(next)` after reviewing actual schema and vector provider, not in already-applied V1–V9. Public `products`/`product_variants` feed index; actual QR/time availability is computed through Java. Cross-shop/unpublished/stale IDs are rechecked before response.

### E. Test gate AI04–AI12

- **AI04**: cross-tenant catalog/query/ID injection cannot leak shop B.
- **AI05**: unpublished/deleted products removed from retrieval and Java response, including stale index.
- **AI06**: no fabricated price/stock/QR availability; Java authoritative verification, no booking action.
- **AI07**: Vietnamese intent parsing, missing dates, invalid size/budget, prompt injection safe behavior.
- **AI08**: provider timeout/429/5xx triggers safe fallback; core catalog/booking still available.
- **AI09**: offline evaluation query set + keyword baseline; Recall@K/Precision@K reproducible.
- **AI10**: latency P95/cost/query/quota logged and measured; thresholds approved after measurement.
- **AI11**: internal auth, input/output sanitization, no secret/PII logging or indexed private material.
- **AI12**: retry/indexing idempotency, per-shop version, publish/unpublish consistency and reindex.

**Common Done rule for all A02 tasks:** implementation + BE/Python/FE where relevant, tests Pass, evidence/commit in Tracker, dependencies ready. No unverified Done or invented benchmark score.

### F. Task specifications

### `A02-01` — Business discovery, use cases & scope gate

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 4h · **Dependency:** `R02-10` · **Tests:** AI06, AI07.

**1) Mục tiêu:** Mô tả yêu cầu tìm trang phục tự nhiên theo dịp, màu, ngân sách, size, pickup/return. Chốt non-goals: không auto booking, không auto pricing, không index dữ liệu riêng tư.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI06, AI07; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** UC-A02-01..05, risk, P2-only plan; mô tả POC fixture tách khỏi release. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-02` — Java ↔ Python contracts, auth and feature flag

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 6h · **Dependency:** `A02-01` · **Tests:** AI04, AI07, AI08, AI11.

**1) Mục tiêu:** Thiết kế `/v1/shops/{slug}/ai/outfit-search` và internal FastAPI `/internal/ai/outfit-search`, request schema, nullable filters, `checkedAt`, `candidateIds`, OpenAPI, error mapping; shop token/signed service identity, quota/rate-limit.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI04, AI07, AI08, AI11; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** Contracts typed, max query length/size, no cross-shop data, feature off by default. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-03` — FastAPI skeleton, CI and tests

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 8h · **Dependency:** `A02-02` · **Tests:** AI08, AI11.

**1) Mục tiêu:** Tạo ai-service Python package app/api, schemas, retrieval, recommendation, tests; uv/venv lock, Dockerfile, health, lint/type/unit, correlation ID, request validation.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI08, AI11; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** Repeatable local run and CI with mock services, no provider key logged. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-04` — Published catalog index lifecycle

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 8h · **Dependency:** `A02-03 + B05/B12` · **Tests:** AI04, AI05, AI12.

**1) Mục tiêu:** Chỉ index products/variants published theo shop_id. Event from existing outbox or reconciliation job; product created/updated/unpublished; upsert/delete idempotent theo hash/version.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI04, AI05, AI12; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** Index stays in sync, unpublish disappears, cross-tenant separation; no private media. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-05` — Vietnamese intent extraction and safe filters

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 8h · **Dependency:** `A02-03` · **Tests:** AI07, AI11.

**1) Mục tiêu:** Chuẩn hóa câu tự nhiên thành category/color/occasion/maxBudget/size/pickup/return; JSON schema validate; prompt injection and unknown slots; hỏi lại thiếu thông tin quan trọng.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI07, AI11; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** No hallucinated structured fields, no arbitrary SQL/API access, safe fallback. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-06` — Hybrid retrieval and product ranking

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 10h · **Dependency:** `A02-04 + A02-05` · **Tests:** AI04, AI05, AI09.

**1) Mục tiêu:** Keyword baseline + embedding/vector (provider/dim configurable), tenant filter, relevance scoring, rank candidate product IDs, explanation short. Chỉ trả ID thuộc shop hợp lệ.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI04, AI05, AI09; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** Measured comparison baseline vs retrieval@K; index version and provider configured. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-07` — Java-authoritative availability and pricing post-filter

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 9h · **Dependency:** `A02-06 + B07/B08` · **Tests:** AI04, AI06, AI08.

**1) Mục tiêu:** Java check shop membership/public visibility, published state, RentalUnit/QR with requested times, quote from Pricing; recheck before response; no promises until hold.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI04, AI06, AI08; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** AI cannot modify or confirm bookings; price/stock never invented; race/repricing handled. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-08` — React storefront intelligent search slice

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 7h · **Dependency:** `A02-07 + F03` · **Tests:** AI06, AI07, AI08.

**1) Mục tiêu:** AI search box and suggestion cards in /shop/{slug}; filters, empty/loading/error states, explain why, checkedAt/quoted price, CTA detail, keyword fallback.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI06, AI07, AI08; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** Real Java API integrated E2E; accessible labels; no untrusted HTML output. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-09` — Security, evaluation, quality, performance & cost

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 8h · **Dependency:** `A02-08` · **Tests:** AI04–AI12.

**1) Mục tiêu:** Create offline Vietnamese query dataset with relevant product IDs; evaluate Recall@K/Precision@K, invalid intent, tenant isolation, latency P95, cost/query, 429/5xx/fallback. Tests with provider mock and seeded Postgres.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI04–AI12; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** All AI04–AI12 pass with evidence; explicit threshold approved after baseline measurements. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

### `A02-10` — Beta decision, documentation and release gate

**Stage:** POST-LAUNCH · **Ưu tiên:** P2 · **Estimate:** 5h · **Dependency:** `A02-09 + R02-10` · **Tests:** AI04–AI12.

**1) Mục tiêu:** Document service diagrams, dataset/evaluation limits, runbook, rollback/feature flag, spending guardrails, tenant leak tests and release go/no-go; independent from A01 Try-On G6.

**2) Artifacts/contracts cần tạo:** Đường dẫn/class chỉ là gợi ý. Ưu tiên Java `backend/.../ai` facade/DTO/adapter và Python `ai-service/app/...` theo sở hữu tương ứng. Thay đổi API/schema phải cập nhật OpenAPI, ERD, SQL migration draft và frontend client nếu liên quan.

**3) Điều kiện nghiệp vụ/security:** Java luôn sở hữu shop scope, dữ liệu công khai, quote/availability và hành động giao dịch; AI output là dữ liệu không tin cậy, phải validate trước khi render/sử dụng. Fallback an toàn, không vi phạm Core invariants.

**4) Tests & edge cases:** AI04–AI12; kiểm cả happy path, dữ liệu trống, shop B, unpublished, 429/timeout nếu liên quan. Dùng fixtures và PostgreSQL/Testcontainers cho behavior DB; không lấy mock provider làm bằng chứng hệ thống live chạy tốt.

**5) Definition of Done:** G7 signed ONLY after pilot R02, quality/security proof and open issues resolved. `Test Status=Pass` + actual evidence/CI/PR + dependencies `Ready` trong Tracker trước khi `Verified`.

---

