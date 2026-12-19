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

## 5. Git, Commit & Pull Request Workflow (GitHub Flow — Bắt buộc)
Mọi AI khi commit hoặc push code trong repo này **bắt buộc tuân thủ GitHub Flow** sau (KHÔNG dùng lại nhánh cá nhân cũ `LongTH` / `LongTH_FE` và KHÔNG push thẳng lên `main`):

1. **Nhánh ngắn hạn theo việc làm (cắt từ `main` mới nhất):**
   - Quy tắc đặt tên: `feat/<tên-tính-năng>`, `fix/<tên-lỗi>`, `chore/<hạng-mục>`, `docs/<tên-tài-liệu>`, `refactor/<phạm-vi>`.
   - Tuyệt đối **không commit/push tiếp lên `LongTH` hoặc `LongTH_FE`**, và **không push trực tiếp lên `main`**.
2. **Atomic Conventional Commits:**
   - Chia commit nhỏ theo từng lớp/task logic (ví dụ: DB migration → Backend API/Service → AI Service → Frontend → Infra/Docs).
   - Format bắt buộc: `<type>(<scope>): <mô tả ngắn gọn>` (`feat(db): ...`, `feat(support): ...`, `feat(ai-service): ...`, `feat(frontend): ...`, `fix(...): ...`, `chore(...): ...`, `docs(...): ...`, `test(...): ...`).
   - Không gom nhiều phân hệ không liên quan vào 1 mega-commit.
   - Tuyệt đối **không** stage/commit file bí mật (`.env*`), ảnh runtime/test (`backend/uploads/`) hoặc thư mục skill cài ngoài (`.agents/skills/`).
3. **Pull Request & CI Gate (dùng `gh` CLI nếu có):**
   - Push nhánh feature lên `origin` → mở PR vào `main` theo mẫu `.github/pull_request_template.md` (`gh pr create --base main --head <branch> ...`).
   - Đợi **GitHub Actions CI** (`.github/workflows/ci.yml`: Backend `mvn test`, AI Service `pytest`, Frontend `typecheck && build`, Docker Compose config) **pass 100% ✅**.
   - Merge PR vào `main` và **xóa nhánh feature ngay** (`gh pr merge <num> --merge --delete-branch` để giữ lịch sử atomic sạch; chỉ dùng `--squash` nếu nhánh có nhiều commit nháp `wip`/`typo`).
   - Sau khi merge, đồng bộ lại local `main` (`git checkout main && git pull origin main`).
4. **Release Tags:**
   - Với mỗi milestone lớn hoàn chỉnh, gắn annotated SemVer tag trên `main` (ví dụ `git tag -a v0.4.0 -m "..." && git push origin v0.4.0`).
5. **Nếu thiếu `gh` hoặc chưa đăng nhập:**
   - Vẫn tạo nhánh `feat/...` + chia atomic commits + `git push -u origin <branch>`, rồi gửi kèm tiêu đề & mô tả PR sẵn để người dùng mở PR trên GitHub (không tự ý merge thẳng local vào `main`).
