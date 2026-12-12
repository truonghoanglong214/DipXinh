# DipXinh — Project Rules & Session Memory Protocol

## 1. Session Startup (Đầu mỗi cuộc hội thoại mới)
- **Đọc [PROJECT_STATE.md](.agents/memory/PROJECT_STATE.md) trước tiên** để nắm ngay:
  - Dự án đang làm tới đâu (BE / FE / Infra).
  - Các quyết định nghiệp vụ hiện hành và những thay đổi mới nhất.
  - Việc đang dở dang và bước tiếp theo.
- Chỉ đọc sâu thêm code hoặc tài liệu trong `docs/` / `Codex-plans/` nếu task hiện tại thực sự cần chi tiết đó.

## 2. Mandatory Memory Update (Sau khi hoàn thành công việc hoặc đổi nghiệp vụ)
Mỗi khi **hoàn thành bất kỳ task/slice/fix nào** hoặc **có thay đổi về nghiệp vụ / scope / API contract**, AI **bắt buộc phải cập nhật** `.agents/memory/PROJECT_STATE.md` trước khi kết thúc phản hồi:

1. **Tiến độ (`Progress Log` & `Current Focus`)**:
   - Ghi rõ đã làm xong gì (kèm Task ID nếu có, ví dụ `B01-xx`, `F01-xx`), file chính đã sửa/tạo, và trạng thái build/typecheck/demo.
   - Cập nhật mục `Next Up` (việc cần làm tiếp theo).
2. **Thay đổi nghiệp vụ (`Business Rules & Decisions Changelog`)**:
   - Nếu người dùng sửa hoặc bổ sung yêu cầu nghiệp vụ, rule tính tiền/cọc/trạng thái, luồng UX hoặc API contract: **cập nhật thẳng vào mục này** (ghi ngày, nội dung cũ → nội dung mới, lý do) và đồng bộ lại phần `Current Business Rules` nếu cần.
3. **Ngắn gọn, thực tế**:
   - Chỉ ghi những gì đã kiểm chứng trong code/tool output (không đoán, không tự đánh dấu `Verified` khi mới code/demo chưa chạy test).

## 3. Skill Routing (Bắt buộc kích hoạt theo loại việc)
Mỗi khi bắt đầu xử lý yêu cầu trong chat mới, AI **phải kích hoạt đúng bộ skill** tương ứng trước khi phân tích hay viết code:

- **Phân tích / bổ sung / sửa nghiệp vụ hoặc tính năng mới:**
  - Dùng `brainstorming` (Superpowers) để làm rõ luồng, edge case và đối chiếu với `PROJECT_STATE.md` trước khi chốt phương án.
  - Nếu có chỉnh sửa nghiệp vụ, **bắt buộc cập nhật** `Business Rules & Decisions Changelog` trong `.agents/memory/PROJECT_STATE.md`.
- **Thiết kế, sửa, hoặc review Frontend (UI/UX, layout, animation):**
  - Luôn đối chiếu `docs/frontend/DESIGN_SYSTEM.md` trước.
  - Dùng `modern-web-guidance` cho chuẩn HTML/CSS/DOM hiện đại.
  - Dùng `design-taste-frontend` (art direction, chống giao diện rập khuôn) và `mobbin` (`best-practices` / `redesign-screen` khi cần tham khảo pattern app thực tế).
  - Dùng `gsap-react`, `gsap-core`, `gsap-scrolltrigger`, `gsap-performance` cho mọi animation/motion.
  - Dùng `chrome-devtools` / `a11y-debugging` để kiểm tra giao diện thực tế trên trình duyệt khi có thể.
- **Debug lỗi hoặc kiểm tra trước khi hoàn thành:**
  - Dùng `systematic-debugging` và `verification-before-completion` (Superpowers).

## 4. Tài liệu nguồn tham chiếu chính
- Kế hoạch triển khai theo phase: `Codex-plans/DipXinh_Phased_BE_FE_Implementation_Plan.md`
- Design System FE: `docs/frontend/DESIGN_SYSTEM.md`
- Tài liệu gốc (v3.1 / v2.1): `DipXinh-docs/DipXinh_AI_Discovery_Update_2026-11-06/`
