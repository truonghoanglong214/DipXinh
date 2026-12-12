import React, { Suspense, lazy } from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { ErrorBoundary } from '@/app/components/ErrorBoundary';
import { ProtectedRoute } from '@/app/guards/ProtectedRoute';
import { AccessDeniedPage } from '@/app/pages/AccessDeniedPage';
import { NotFoundPage } from '@/app/pages/NotFoundPage';
import { ServerErrorPage } from '@/app/pages/ServerErrorPage';
import { demoStore } from '@/devtools/demo-store';
import { LoadingState } from '@/shared/ui';
import { renderDashboardRoutes } from './dashboard.routes';
import { renderPlatformRoutes } from './platform.routes';
import { renderStorefrontRoutes } from './storefront.routes';

const IS_DEV_TOOLS_ENABLED =
  import.meta.env.DEV || import.meta.env.VITE_ENABLE_DEV_TOOLS === 'true';

// Lazy-loaded portal entry points (keeps initial bundle lightweight)
const App = lazy(() => import('@/app/App'));
const LoginPage = lazy(() =>
  import('@/features/auth/pages/LoginPage').then((m) => ({ default: m.LoginPage }))
);
const RegisterPage = lazy(() =>
  import('@/features/auth/pages/RegisterPage').then((m) => ({ default: m.RegisterPage }))
);
const ForgotPasswordPage = lazy(() =>
  import('@/features/auth/pages/ForgotPasswordPage').then((m) => ({
    default: m.ForgotPasswordPage,
  }))
);
const AccountSessionsPage = lazy(() =>
  import('@/features/auth/pages/AccountSessionsPage').then((m) => ({
    default: m.AccountSessionsPage,
  }))
);
const CustomerOrdersPage = lazy(() =>
  import('@/features/storefront/customer-orders/CustomerOrdersPage').then((m) => ({
    default: m.CustomerOrdersPage,
  }))
);
const UIShowcasePage = lazy(() =>
  import('@/devtools/UIShowcasePage').then((m) => ({ default: m.UIShowcasePage }))
);
const DevSimulatorToolbar = lazy(() =>
  import('@/devtools/DevSimulatorToolbar').then((m) => ({ default: m.DevSimulatorToolbar }))
);

const RouteLoadingFallback: React.FC = () => (
  <div className="min-h-screen bg-canvas flex items-center justify-center">
    <LoadingState message="Đang tải không gian làm việc..." />
  </div>
);

export const AppRouter: React.FC = () => {
  const defaultShopSlug = demoStore.getCurrentShop().slug;

  return (
    <ErrorBoundary>
      <Suspense fallback={<RouteLoadingFallback />}>
        <Routes>
          {/* Public Marketing & Auth */}
          <Route path="/" element={<App />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/auth/login" element={<Navigate to="/login" replace />} />
          <Route path="/register" element={<RegisterPage />} />
          <Route path="/auth/register" element={<Navigate to="/register" replace />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route
            path="/account/security"
            element={
              <ProtectedRoute>
                <AccountSessionsPage />
              </ProtectedRoute>
            }
          />
          <Route
            path="/account/orders"
            element={
              <ProtectedRoute>
                <CustomerOrdersPage />
              </ProtectedRoute>
            }
          />

          {/* Dev-only Design System Showcase */}
          {IS_DEV_TOOLS_ENABLED && <Route path="/showcase" element={<UIShowcasePage />} />}

          {/* Portal Routes */}
          {renderStorefrontRoutes(defaultShopSlug)}
          {renderDashboardRoutes(defaultShopSlug)}
          {renderPlatformRoutes()}

          {/* Error Routes */}
          <Route path="/403" element={<AccessDeniedPage />} />
          <Route path="/access-denied" element={<AccessDeniedPage />} />
          <Route path="/platform/access-denied" element={<AccessDeniedPage />} />
          <Route path="/500" element={<ServerErrorPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Routes>

        {IS_DEV_TOOLS_ENABLED && <DevSimulatorToolbar />}
      </Suspense>
    </ErrorBoundary>
  );
};
