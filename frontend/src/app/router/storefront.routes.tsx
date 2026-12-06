import { lazy } from 'react';
import { Navigate, Route } from 'react-router-dom';

const StorefrontLayout = lazy(() =>
  import('@/app/layouts/StorefrontLayout').then((m) => ({ default: m.StorefrontLayout }))
);
const StorefrontHomeView = lazy(() =>
  import('@/features/storefront/views/StorefrontHomeView').then((m) => ({
    default: m.StorefrontHomeView,
  }))
);
const StorefrontCatalogView = lazy(() =>
  import('@/features/storefront/views/StorefrontCatalogView').then((m) => ({
    default: m.StorefrontCatalogView,
  }))
);
const DashboardSubpagePlaceholder = lazy(() =>
  import('@/features/shop-dashboard/views/ShopDashboardHomeView').then((m) => ({
    default: m.DashboardSubpagePlaceholder,
  }))
);

export function renderStorefrontRoutes(defaultShopSlug: string) {
  return (
    <>
      <Route path="/shop/:slug" element={<StorefrontLayout />}>
        <Route index element={<StorefrontHomeView />} />
        <Route path="catalog" element={<StorefrontCatalogView />} />
        <Route
          path="fitting"
          element={
            <DashboardSubpagePlaceholder
              title="Đặt Lịch Hẹn Thử Đồ Trực Tiếp"
              description="Chọn ngày và khung giờ để đến showroom thử trang phục trực tiếp cùng nhân viên."
            />
          }
        />
        <Route
          path="about"
          element={
            <DashboardSubpagePlaceholder
              title="Về Thương Hiệu Cửa Hàng"
              description="Câu chuyện thương hiệu, chính sách cọc và quy trình chăm sóc trang phục."
            />
          }
        />
      </Route>

      <Route path="/shop" element={<Navigate to={`/shop/${defaultShopSlug}`} replace />} />
    </>
  );
}
