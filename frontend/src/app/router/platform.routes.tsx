import { lazy } from 'react';
import { Navigate, Route } from 'react-router-dom';
import { PlatformRoleGuard } from '@/app/guards/PlatformRoleGuard';

const PlatformAdminLayout = lazy(() =>
  import('@/app/layouts/PlatformAdminLayout').then((m) => ({ default: m.PlatformAdminLayout }))
);
const PlatformOverviewPage = lazy(() =>
  import('@/features/platform/PlatformOverviewPage').then((m) => ({
    default: m.PlatformOverviewPage,
  }))
);
const PlatformTenantsPage = lazy(() =>
  import('@/features/platform/PlatformTenantsPage').then((m) => ({
    default: m.PlatformTenantsPage,
  }))
);
const PlatformSystemPage = lazy(() =>
  import('@/features/platform/PlatformSystemPage').then((m) => ({
    default: m.PlatformSystemPage,
  }))
);
const PlatformUsersPage = lazy(() =>
  import('@/features/platform/PlatformUsersPage').then((m) => ({
    default: m.PlatformUsersPage,
  }))
);
const PlatformPlansPage = lazy(() =>
  import('@/features/platform/PlatformPlansPage').then((m) => ({
    default: m.PlatformPlansPage,
  }))
);
const PlatformTicketsPage = lazy(() =>
  import('@/features/platform/PlatformTicketsPage').then((m) => ({
    default: m.PlatformTicketsPage,
  }))
);

export function renderPlatformRoutes() {
  return (
    <>
      <Route element={<PlatformRoleGuard requiredRole="ROLE_PLATFORM_ADMIN" />}>
        <Route path="/platform" element={<PlatformAdminLayout />}>
          <Route index element={<PlatformOverviewPage />} />
          <Route path="shops" element={<PlatformTenantsPage />} />
          <Route path="users" element={<PlatformUsersPage />} />
          <Route path="plans" element={<PlatformPlansPage />} />
          <Route path="tickets" element={<PlatformTicketsPage />} />
          <Route path="subscriptions" element={<Navigate to="/platform/shops" replace />} />
          <Route path="invoices" element={<Navigate to="/platform/shops" replace />} />
          <Route path="system" element={<PlatformSystemPage />} />
        </Route>
      </Route>

      <Route path="/admin" element={<Navigate to="/platform" replace />} />
      <Route path="/admin/*" element={<Navigate to="/platform" replace />} />
    </>
  );
}
