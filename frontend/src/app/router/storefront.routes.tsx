import { lazy } from 'react';
import { Navigate, Route } from 'react-router-dom';

const StorefrontLayout = lazy(() =>
  import('@/app/layouts/StorefrontLayout').then((m) => ({ default: m.StorefrontLayout }))
);
const StorefrontHomePage = lazy(() =>
  import('@/features/storefront/home/StorefrontHomePage').then((m) => ({
    default: m.StorefrontHomePage,
  }))
);
const StorefrontAboutPage = lazy(() =>
  import('@/features/storefront/home/StorefrontAboutPage').then((m) => ({
    default: m.StorefrontAboutPage,
  }))
);
const ProductListPage = lazy(() =>
  import('@/features/storefront/catalog/ProductListPage').then((m) => ({
    default: m.ProductListPage,
  }))
);
const ProductDetailPage = lazy(() =>
  import('@/features/storefront/catalog/ProductDetailPage').then((m) => ({
    default: m.ProductDetailPage,
  }))
);
const RentCheckoutPage = lazy(() =>
  import('@/features/storefront/booking/RentCheckoutPage').then((m) => ({
    default: m.RentCheckoutPage,
  }))
);
const FittingBookingPage = lazy(() =>
  import('@/features/storefront/booking/FittingBookingPage').then((m) => ({
    default: m.FittingBookingPage,
  }))
);
const SaleCheckoutPage = lazy(() =>
  import('@/features/storefront/cart-sales/SaleCheckoutPage').then((m) => ({
    default: m.SaleCheckoutPage,
  }))
);
const PublicOrderTrackingPage = lazy(() =>
  import('@/features/storefront/order-tracking/PublicOrderTrackingPage').then((m) => ({
    default: m.PublicOrderTrackingPage,
  }))
);

export function renderStorefrontRoutes(defaultShopSlug?: string) {
  return (
    <>
      <Route path="/shop/:slug" element={<StorefrontLayout />}>
        <Route index element={<StorefrontHomePage />} />
        <Route path="products" element={<ProductListPage />} />
        <Route path="products/:productId" element={<ProductDetailPage />} />
        <Route path="checkout/rent" element={<RentCheckoutPage />} />
        <Route path="checkout/buy" element={<SaleCheckoutPage />} />
        <Route path="catalog" element={<Navigate to="../products" replace />} />
        <Route path="fitting" element={<FittingBookingPage />} />
        <Route path="about" element={<StorefrontAboutPage />} />
        <Route path="track" element={<PublicOrderTrackingPage />} />
      </Route>

      <Route
        path="/shop"
        element={<Navigate to={defaultShopSlug ? `/shop/${defaultShopSlug}` : '/'} replace />}
      />
    </>
  );
}
