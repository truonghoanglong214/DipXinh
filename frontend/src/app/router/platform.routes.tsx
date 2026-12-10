import { lazy } from 'react';
import { Navigate, Route } from 'react-router-dom';
import { PlatformRoleGuard } from '@/app/guards/PlatformRoleGuard';

const PlatformAdminLayout = lazy(() =>
  import('@/app/layouts/PlatformAdminLayout').then((m) => ({ default: m.PlatformAdminLayout }))
);
const PlatformOverviewView = lazy(() =>
  import('@/features/platform/views/PlatformOverviewView').then((m) => ({
    default: m.PlatformOverviewView,
  }))
);
const PlatformSubpagePlaceholder = lazy(() =>
  import('@/features/platform/views/PlatformOverviewView').then((m) => ({
    default: m.PlatformSubpagePlaceholder,
  }))
);

export function renderPlatformRoutes() {
  return (
    <>
      <Route element={<PlatformRoleGuard requiredRole="ROLE_PLATFORM_ADMIN" />}>
        <Route path="/platform" element={<PlatformAdminLayout />}>
          <Route index element={<PlatformOverviewView />} />
          <Route
            path="shops"
            element={
              <PlatformSubpagePlaceholder
                title="Quản Lý Danh Sách Tenants Cửa Hàng"
                specId="F04-02 / F04-03"
                description="Khảo sát shop theo trạng thái trial/plan/quota, phê duyệt đối tác mới, đình chỉ hoặc kích hoạt lại shop."
              />
            }
          />
          <Route
            path="plans"
            element={
              <PlatformSubpagePlaceholder
                title="Cấu Hình Gói Dịch Vụ SaaS & Quota"
                specId="F04-04"
                description="Cấu hình bảng giá gói Trial, Starter, Growth, hạn mức staff/QR unretired và chính sách hạ gói."
              />
            }
          />
          <Route
            path="subscriptions"
            element={
              <PlatformSubpagePlaceholder
                title="Quản Lý Đăng Ký Thuê Bao"
                specId="F04-05"
                description="Giám sát kỳ hạn thanh toán, thời gian ân hạn 3 ngày (grace period) và lịch sử chuyển đổi gói."
              />
            }
          />
          <Route
            path="invoices"
            element={
              <PlatformSubpagePlaceholder
                title="Hóa Đơn SaaS & Đối Soát Ngân Hàng"
                specId="F04-06"
                description="Chỉ SystemAdmin được đối soát và xác minh phí SaaS thanh toán qua ủy nhiệm chi ngân hàng."
              />
            }
          />
          <Route
            path="system"
            element={
              <PlatformSubpagePlaceholder
                title="Trạng Thái Hệ Thống & Hàng Đợi Outbox"
                specId="F04-07"
                description="Giám sát tiến trình retry tự động của transactional outbox worker và lịch sử kiểm toán audit log."
              />
            }
          />
        </Route>
      </Route>

      <Route path="/admin" element={<Navigate to="/platform" replace />} />
      <Route path="/admin/*" element={<Navigate to="/platform" replace />} />
    </>
  );
}
