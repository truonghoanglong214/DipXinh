import React, { createContext, useCallback, useContext, useEffect, useState, type ReactNode } from 'react';
import { ApiClientError, tokenManager } from '@/shared/http';
import { shopApi, type BackendShopResponse } from '@/domains/tenant';
import { authApi } from './auth.api';
import type { AuthUser, UserRole } from './auth.types';

export interface AuthContextValue {
  user: AuthUser | null;
  shops: BackendShopResponse[];
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (email: string, password: string) => Promise<AuthUser>;
  logout: () => Promise<void>;
  switchShop: (shopSlug: string) => void;
  refreshShops: (preferredSlug?: string) => Promise<BackendShopResponse[]>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

function mapShopRoleCode(roleCode?: 'OWNER' | 'MANAGER' | 'STAFF'): UserRole {
  if (roleCode === 'OWNER') return 'ROLE_SHOP_OWNER';
  if (roleCode === 'MANAGER') return 'ROLE_SHOP_MANAGER';
  if (roleCode === 'STAFF') return 'ROLE_SHOP_STAFF';
  return 'ROLE_CUSTOMER';
}

function resolveUserRole(
  isPlatformAdmin: boolean,
  shops: BackendShopResponse[],
  activeSlug: string
): UserRole {
  if (isPlatformAdmin) return 'ROLE_PLATFORM_ADMIN';
  const activeShop = shops.find((s) => s.slug === activeSlug) || shops[0];
  if (activeShop) return mapShopRoleCode(activeShop.roleCode);
  return 'ROLE_CUSTOMER';
}

export const AuthProvider: React.FC<{ children: ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [shops, setShops] = useState<BackendShopResponse[]>([]);
  const shopsRef = React.useRef<BackendShopResponse[]>([]);
  const [isLoading, setIsLoading] = useState(true);

  const updateShopsState = useCallback((nextShops: BackendShopResponse[]) => {
    shopsRef.current = nextShops;
    setShops(nextShops);
  }, []);

  const fetchUserShops = useCallback(async (preferredSlug?: string): Promise<BackendShopResponse[]> => {
    try {
      const backendShops = (await shopApi.getMyShops()) || [];
      updateShopsState(backendShops);
      setUser((prev) => {
        if (!prev) return null;
        const activeSlug =
          preferredSlug && backendShops.some((s) => s.slug === preferredSlug)
            ? preferredSlug
            : prev.currentShopSlug && backendShops.some((s) => s.slug === prev.currentShopSlug)
              ? prev.currentShopSlug
              : backendShops[0]?.slug || '';
        return {
          ...prev,
          shopIds: backendShops.map((s) => s.id),
          currentShopSlug: activeSlug,
          role: resolveUserRole(prev.platformAdmin, backendShops, activeSlug),
        };
      });
      return backendShops;
    } catch {
      return [];
    }
  }, [updateShopsState]);

  useEffect(() => {
    const restoreSession = async () => {
      try {
        const data = await authApi.refresh();
        if (data?.accessToken && data?.user) {
          tokenManager.setAccessToken(data.accessToken);
          const isPlatformAdmin = Boolean(data.user.platformAdmin);

          let backendShops: BackendShopResponse[] = [];
          try {
            backendShops = await shopApi.getMyShops();
          } catch {
            backendShops = [];
          }
          updateShopsState(backendShops);

          const activeSlug = backendShops[0]?.slug || '';
          const authenticatedUser: AuthUser = {
            id: String(data.user.id),
            email: data.user.email,
            displayName: data.user.displayName || data.user.email,
            platformAdmin: isPlatformAdmin,
            emailVerified: data.user.emailVerified ?? true,
            role: resolveUserRole(isPlatformAdmin, backendShops, activeSlug),
            shopIds: backendShops.map((s) => s.id),
            currentShopSlug: activeSlug,
          };

          setUser(authenticatedUser);
        }
      } catch {
        setUser(null);
        updateShopsState([]);
      } finally {
        setIsLoading(false);
      }
    };

    restoreSession();

    const handleUnauthorized = () => {
      setUser(null);
      setShops([]);
      tokenManager.clearAccessToken();
    };

    window.addEventListener('dipxinh_unauthorized', handleUnauthorized);
    return () => {
      window.removeEventListener('dipxinh_unauthorized', handleUnauthorized);
    };
  }, []);

  const login = async (email: string, password: string): Promise<AuthUser> => {
    setIsLoading(true);
    const trimmedEmail = email.trim().toLowerCase();

    try {
      const loginData = await authApi.login({ email: trimmedEmail, password });
      if (!loginData?.accessToken) {
        throw new ApiClientError({ message: 'Phản hồi từ máy chủ không hợp lệ.' });
      }

      tokenManager.setAccessToken(loginData.accessToken);
      const isPlatformAdmin = Boolean(loginData.user.platformAdmin);

      let backendShops: BackendShopResponse[] = [];
      try {
        backendShops = await shopApi.getMyShops();
      } catch {
        backendShops = [];
      }
      updateShopsState(backendShops);

      const activeSlug = backendShops[0]?.slug || '';
      const authenticatedUser: AuthUser = {
        id: String(loginData.user.id),
        email: loginData.user.email,
        displayName: loginData.user.displayName || trimmedEmail,
        platformAdmin: isPlatformAdmin,
        emailVerified: loginData.user.emailVerified ?? true,
        role: resolveUserRole(isPlatformAdmin, backendShops, activeSlug),
        shopIds: backendShops.map((s) => s.id),
        currentShopSlug: activeSlug,
      };

      setUser(authenticatedUser);
      return authenticatedUser;
    } finally {
      setIsLoading(false);
    }
  };

  const logout = async (): Promise<void> => {
    try {
      await authApi.logout();
    } finally {
      tokenManager.clearAccessToken();
      setUser(null);
      updateShopsState([]);
    }
  };

  const switchShop = useCallback(
    (shopSlug: string): void => {
      setUser((prev) => {
        if (!prev) return null;
        return {
          ...prev,
          currentShopSlug: shopSlug,
          role: resolveUserRole(prev.platformAdmin, shopsRef.current, shopSlug),
        };
      });
    },
    []
  );

  return (
    <AuthContext.Provider
      value={{
        user,
        shops,
        isAuthenticated: Boolean(user),
        isLoading,
        login,
        logout,
        switchShop,
        refreshShops: fetchUserShops,
      }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export const useAuth = (): AuthContextValue => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
};
