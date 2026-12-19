import { lazy } from 'react';
import { Navigate, Route } from 'react-router-dom';
import { ProtectedRoute } from '@/app/guards/ProtectedRoute';
import { RoleGuard } from '@/app/guards/RoleGuard';

const ShopDashboardLayout = lazy(() =>
  import('@/app/layouts/ShopDashboardLayout').then((m) => ({ default: m.ShopDashboardLayout }))
);
const ShopSelectorPage = lazy(() =>
  import('@/features/dashboard/customers-staff/ShopSelectorPage').then((m) => ({
    default: m.ShopSelectorPage,
  }))
);
const TodayDeskPage = lazy(() =>
  import('@/features/dashboard/overview/TodayDeskPage').then((m) => ({
    default: m.TodayDeskPage,
  }))
);
const OrdersPage = lazy(() =>
  import('@/features/dashboard/orders/OrdersPage').then((m) => ({
    default: m.OrdersPage,
  }))
);
const InventoryPage = lazy(() =>
  import('@/features/dashboard/inventory/InventoryPage').then((m) => ({
    default: m.InventoryPage,
  }))
);
const FinancePage = lazy(() =>
  import('@/features/dashboard/finance/FinancePage').then((m) => ({
    default: m.FinancePage,
  }))
);
const CustomersStaffPage = lazy(() =>
  import('@/features/dashboard/customers-staff/CustomersStaffPage').then((m) => ({
    default: m.CustomersStaffPage,
  }))
);
const ShopSettingsPage = lazy(() =>
  import('@/features/dashboard/settings/ShopSettingsPage').then((m) => ({
    default: m.ShopSettingsPage,
  }))
);
const SchedulePage = lazy(() =>
  import('@/features/dashboard/schedule/SchedulePage').then((m) => ({
    default: m.SchedulePage,
  }))
);
const ShopSupportPage = lazy(() =>
  import('@/features/dashboard/support/ShopSupportPage').then((m) => ({
    default: m.ShopSupportPage,
  }))
);
const ShopInboxPage = lazy(() =>
  import('@/features/dashboard/inbox/ShopInboxPage').then((m) => ({
    default: m.ShopInboxPage,
  }))
);

export function renderDashboardRoutes(defaultShopSlug?: string) {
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
        <Route index element={<TodayDeskPage />} />

        {/* 2. Đơn hàng Cho thuê & Giao nhận */}
        <Route path="orders" element={<OrdersPage />} />

        {/* 2b. Hộp thư Khách hàng (Storefront Chat & AI Copilot) */}
        <Route path="inbox" element={<ShopInboxPage />} />

        {/* 3. Lịch trống & Phòng thử đồ */}
        <Route path="schedule" element={<SchedulePage />} />

        {/* 4. Sản phẩm & Tồn kho (Không QR) */}
        <Route path="inventory" element={<InventoryPage />} />

        {/* 5. Tài chính, Doanh thu & Tiền cọc */}
        <Route
          path="finance"
          element={
            <RoleGuard allowedRoles={['ROLE_SHOP_OWNER', 'ROLE_SHOP_MANAGER', 'ROLE_PLATFORM_ADMIN']}>
              <FinancePage />
            </RoleGuard>
          }
        />

        {/* 6. Khách hàng & Nhân sự */}
        <Route path="customers-staff" element={<CustomersStaffPage />} />

        {/* 7. Cấu hình cửa hàng & Gói cước */}
        <Route
          path="settings"
          element={
            <RoleGuard allowedRoles={['ROLE_SHOP_OWNER', 'ROLE_SHOP_MANAGER', 'ROLE_PLATFORM_ADMIN']}>
              <ShopSettingsPage />
            </RoleGuard>
          }
        />

        {/* 8. Hỗ trợ & Báo lỗi hệ thống (OWNER / MANAGER, kể cả shop tạm khóa) */}
        <Route
          path="support"
          element={
            <RoleGuard allowedRoles={['ROLE_SHOP_OWNER', 'ROLE_SHOP_MANAGER', 'ROLE_PLATFORM_ADMIN']}>
              <ShopSupportPage />
            </RoleGuard>
          }
        />

        {/* Legacy Route Redirects (Zero Broken Links) */}
        <Route path="products" element={<Navigate to="../inventory" replace />} />
        <Route path="inventory/units" element={<Navigate to="../inventory" replace />} />
        <Route path="availability" element={<Navigate to="../schedule" replace />} />
        <Route path="inventory/availability" element={<Navigate to="../schedule" replace />} />
        <Route path="fittings" element={<Navigate to="../schedule?tab=fittings" replace />} />
        <Route path="staff" element={<Navigate to="../customers-staff?tab=staff" replace />} />
        <Route path="settings/policies" element={<Navigate to="../settings" replace />} />
      </Route>

      <Route
        path="/dashboard"
        element={
          <Navigate
            to={defaultShopSlug ? `/dashboard/${defaultShopSlug}` : '/dashboard/select-shop'}
            replace
          />
        }
      />
    </>
  );
}
