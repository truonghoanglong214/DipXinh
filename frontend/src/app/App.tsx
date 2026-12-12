import { useEffect, useState } from 'react';
import { Navigate, useNavigate, useSearchParams } from 'react-router-dom';
import { AppHeader } from '@/app/layouts/AppHeader';
import { MarketingHomePage } from '@/features/marketing/pages/MarketingHomePage';
import { demoStore } from '@/devtools/demo-store';

export default function App() {
  const [, setStoreVersion] = useState(0);
  const [searchParams] = useSearchParams();
  const navigate = useNavigate();

  useEffect(() => {
    const handleUpdate = () => setStoreVersion((v) => v + 1);
    window.addEventListener('dipxinh_store_updated', handleUpdate);
    return () => {
      window.removeEventListener('dipxinh_store_updated', handleUpdate);
    };
  }, []);

  const currentShop = demoStore.getCurrentShop();

  const viewParam = searchParams.get('view');
  if (viewParam === 'dashboard') {
    return <Navigate to={`/dashboard/${currentShop.slug}`} replace />;
  }
  if (viewParam === 'storefront') {
    return <Navigate to={`/shop/${currentShop.slug}/products`} replace />;
  }
  if (viewParam === 'showcase') {
    return <Navigate to="/showcase" replace />;
  }

  return (
    <div className="min-h-screen bg-canvas flex flex-col font-sans">
      <AppHeader currentShop={currentShop} />

      <main className="flex-1">
        <MarketingHomePage
          currentShop={currentShop}
          onGoToStorefront={() => navigate(`/shop/${currentShop.slug}/products`)}
          onGoToDashboard={() => navigate(`/dashboard/${currentShop.slug}`)}
          onOpenCreateShop={() => navigate('/register')}
        />
      </main>
    </div>
  );
}
