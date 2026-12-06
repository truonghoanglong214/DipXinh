import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router-dom';
import { AppRouter } from '@/app/router/AppRouter';
import { TenantThemeScope, ToastProvider } from '@/shared/ui';
import { AuthProvider } from '@/features/auth/context/AuthContext';
import '@/styles/globals.css';

createRoot(document.getElementById('root')!).render(
  <BrowserRouter>
    <TenantThemeScope>
      <ToastProvider>
        <AuthProvider>
          <AppRouter />
        </AuthProvider>
      </ToastProvider>
    </TenantThemeScope>
  </BrowserRouter>
);
