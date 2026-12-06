import { lazy } from 'react';
import { Navigate, Route } from 'react-router-dom';
import { ProtectedRoute } from '@/app/guards/ProtectedRoute';
import { RoleGuard } from '@/app/guards/RoleGuard';

const ShopDashboardLayout = lazy(() =>
  import('@/app/layouts/ShopDashboardLayout').then((m) => ({ default: m.ShopDashboardLayout }))
);
const ShopSelectorPage = lazy(() =>
  import('@/features/shop-dashboard/pages/ShopSelectorPage').then((m) => ({
    default: m.ShopSelectorPage,
  }))
);
const ShopDashboardHomeView = lazy(() =>
  import('@/features/shop-dashboard/views/ShopDashboardHomeView').then((m) => ({
    default: m.ShopDashboardHomeView,
  }))
);
const DashboardSubpagePlaceholder = lazy(() =>
  import('@/features/shop-dashboard/views/ShopDashboardHomeView').then((m) => ({
    default: m.DashboardSubpagePlaceholder,
  }))
);
const ShopInventoryView = lazy(() =>
  import('@/features/shop-dashboard/views/inventory/ShopInventoryView').then((m) => ({
    default: m.ShopInventoryView,
  }))
);
const RentalPoliciesView = lazy(() =>
  import('@/features/shop-dashboard/views/policies/RentalPoliciesView').then((m) => ({
    default: m.RentalPoliciesView,
  }))
);
const AvailabilityInspectorView = lazy(() =>
  import('@/features/shop-dashboard/views/availability/AvailabilityInspectorView').then((m) => ({
    default: m.AvailabilityInspectorView,
  }))
);

export function renderDashboardRoutes(defaultShopSlug: string) {
  return (
    <>
      <Route
        path="/dashboard/select-shop"
        element={
          <ProtectedRoute>
            <ShopSelectorPage />
          </ProtectedRoute>
        }
      />

      <Route
        path="/dashboard/:shopSlug"
        element={
          <ProtectedRoute>
            <RoleGuard
              allowedRoles={[
                'ROLE_SHOP_OWNER',
                'ROLE_SHOP_MANAGER',
                'ROLE_SHOP_STAFF',
                'ROLE_PLATFORM_ADMIN',
              ]}
            >
              <ShopDashboardLayout />
            </RoleGuard>
          </ProtectedRoute>
        }
      >
        <Route index element={<ShopDashboardHomeView />} />
        <Route path="inventory" element={<ShopInventoryView />} />
        <Route path="products" element={<ShopInventoryView />} />
        <Route path="inventory/units" element={<ShopInventoryView />} />
        <Route
          path="orders"
          element={
            <DashboardSubpagePlaceholder
              title="Quản Lý Đơn Thuê & Giữ Chỗ"
              description="Duyệt đơn, gán mã QR thực thể, theo dõi giữ chỗ 2 chặng và xác nhận đơn thuê."
            />
          }
        />
        <Route
          path="finance"
          element={
            <DashboardSubpagePlaceholder
              title="Đối Soát Tài Chính & Hoàn Ký Quỹ"
              description="Nhật ký chuyển khoản cọc, biên bản sự cố và lệnh hoàn cọc ngân hàng đã xác minh."
            />
          }
        />
        <Route
          path="fittings"
          element={
            <DashboardSubpagePlaceholder
              title="Quản Lý Lịch Hẹn Thử Đồ"
              description="Sắp xếp thời gian tiếp đón khách hàng đến thử trang phục tại showroom."
            />
          }
        />
        <Route
          path="staff"
          element={
            <DashboardSubpagePlaceholder
              title="Nhân Viên & Phân Quyền Vận Hành"
              description="Cấu hình danh mục quyền hạn cho vai trò Quản lý (Manager) và Nhân viên (Staff)."
            />
          }
        />
        <Route path="settings" element={<RentalPoliciesView />} />
        <Route path="settings/policies" element={<RentalPoliciesView />} />
        <Route path="availability" element={<AvailabilityInspectorView />} />
        <Route path="inventory/availability" element={<AvailabilityInspectorView />} />
      </Route>

      <Route path="/dashboard" element={<Navigate to={`/dashboard/${defaultShopSlug}`} replace />} />
    </>
  );
}
