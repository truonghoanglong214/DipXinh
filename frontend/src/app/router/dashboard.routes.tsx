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
        {/* 1. Bàn làm việc ca trực */}
        <Route index element={<ShopDashboardHomeView />} />

        {/* 2. Đơn hàng & Giao nhận QR */}
        <Route
          path="orders"
          element={
            <DashboardSubpagePlaceholder
              title="Đơn Hàng & Giao Nhận QR"
              description="Quản lý vòng đời đơn thuê (Hold 2 chặng 1A, Staff Review Hold 2A, No-Show 3A), Trạm Quét QR Giao/Trả và Đơn Bán."
            />
          }
        />

        {/* 3. Lịch khả dụng QR & Phòng thử đồ */}
        <Route path="schedule" element={<AvailabilityInspectorView />} />

        {/* 4. Sản phẩm & Kho QR / Kho Bán */}
        <Route path="inventory" element={<ShopInventoryView />} />

        {/* 5. Tài chính, Sổ cái Cọc & Sự cố */}
        <Route
          path="finance"
          element={
            <DashboardSubpagePlaceholder
              title="Tài Chính, Sổ Cái Cọc & Sự Cố"
              description="Hàng đợi đối soát chuyển khoản, xử lý sự cố DISPUTED (5A) và lệnh hoàn cọc 2 bước có bảo vệ open_incident_exposure."
            />
          }
        />

        {/* 6. Khách hàng & Nhân sự */}
        <Route
          path="customers-staff"
          element={
            <DashboardSubpagePlaceholder
              title="Khách Hàng & Nhân Sự"
              description="Hồ sơ khách hàng (số đo 3 vòng, lịch sử thuê/mua, waitlist), mời nhân viên và ma trận phân quyền RBAC."
            />
          }
        />

        {/* 7. Cấu hình cửa hàng & Gói cước */}
        <Route path="settings" element={<RentalPoliciesView />} />

        {/* Legacy Route Redirects (Zero Broken Links) */}
        <Route path="products" element={<Navigate to="../inventory" replace />} />
        <Route path="inventory/units" element={<Navigate to="../inventory" replace />} />
        <Route path="availability" element={<Navigate to="../schedule" replace />} />
        <Route path="inventory/availability" element={<Navigate to="../schedule" replace />} />
        <Route path="fittings" element={<Navigate to="../schedule?tab=fittings" replace />} />
        <Route path="staff" element={<Navigate to="../customers-staff?tab=staff" replace />} />
        <Route path="settings/policies" element={<Navigate to="../settings" replace />} />
      </Route>

      <Route path="/dashboard" element={<Navigate to={`/dashboard/${defaultShopSlug}`} replace />} />
    </>
  );
}
