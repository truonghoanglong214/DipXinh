import { Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { AppHeader } from '@/app/layouts/AppHeader';
import { useAuth } from '@/domains/auth';
import { mapBackendShopToShop } from '@/domains/tenant';
import { MarketingHomePage } from '@/features/marketing/pages/MarketingHomePage';

export default function App() {
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();
  const { user, shops, isAuthenticated } = useAuth();

  const isPlatformAdmin = user?.role === 'ROLE_PLATFORM_ADMIN';
  const rawShop = shops.find((s) => s.slug === user?.currentShopSlug) || shops[0] || null;
  const currentShop = rawShop ? mapBackendShopToShop(rawShop) : null;
  const dashboardTarget = isPlatformAdmin
    ? '/platform'
    : currentShop
      ? `/dashboard/${currentShop.slug}`
      : isAuthenticated
        ? '/dashboard/select-shop'
        : '/login';
  const storefrontTarget = currentShop ? `/shop/${currentShop.slug}/products` : '/register';

  const viewParam = searchParams.get('view');
  if (viewParam === 'dashboard') {
    return <Navigate to={dashboardTarget} replace />;
  }
  if (viewParam === 'storefront') {
    return <Navigate to={storefrontTarget} replace />;
  }

  return (
    <div className="min-h-screen bg-canvas flex flex-col font-sans">
      <AppHeader currentShop={currentShop} />

      <main className="flex-1">
        <MarketingHomePage
          currentShop={currentShop}
          onGoToStorefront={() => navigate(storefrontTarget)}
          onGoToDashboard={() => navigate(dashboardTarget)}
          onOpenCreateShop={() => navigate('/register')}
        />
      </main>
    </div>
  );
}
