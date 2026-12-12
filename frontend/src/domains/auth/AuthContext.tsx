import React, { createContext, useContext, useEffect, useState, type ReactNode } from 'react';
import { ApiClientError, tokenManager } from '@/shared/http';
import { shopApi, type BackendShopResponse } from '@/domains/tenant';
import { demoStore } from '@/devtools/demo-store';
import { authApi } from './auth.api';
import {
  inferRoleFromEmail,
  mapAuthRoleToDomainRole,
  type AuthUser,
  type LoginResponseDto,
  type UserRole,
} from './auth.types';

export interface AuthContextValue {
  user: AuthUser | null;
  isAuthenticated: boolean;
  isLoading: boolean;
  login: (email: string, password: string) => Promise<AuthUser>;
  logout: () => Promise<void>;
  switchShop: (shopSlug: string) => void;
  setDemoRole: (role: UserRole, shopSlug?: string) => void;
  refreshShops: () => Promise<BackendShopResponse[]>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

interface DemoAccountSeed {
  email: string;
  password: string;
  role: UserRole;
  displayName: string;
  shopSlug: string;
  shopIds: string[];
}

export const DEMO_ACCOUNTS: Record<string, DemoAccountSeed> = {
  'owner@dipxinh.vn': {
    email: 'owner@dipxinh.vn',
    password: 'Owner@123456',
    role: 'ROLE_SHOP_OWNER',
    displayName: 'Lê Thu Thảo (Chủ Shop)',
    shopSlug: 'aurora-boutique',
    shopIds: ['aurora-boutique', 'shop-1'],
  },
  'manager@dipxinh.vn': {
    email: 'manager@dipxinh.vn',
    password: 'Manager@123456',
    role: 'ROLE_SHOP_MANAGER',
    displayName: 'Trần Hoàng Nam (Quản Lý)',
    shopSlug: 'aurora-boutique',
    shopIds: ['aurora-boutique', 'shop-1'],
  },
  'staff@dipxinh.vn': {
    email: 'staff@dipxinh.vn',
    password: 'Staff@123456',
    role: 'ROLE_SHOP_STAFF',
    displayName: 'Nguyễn Thùy Linh (Nhân Viên Quầy)',
    shopSlug: 'aurora-boutique',
    shopIds: ['aurora-boutique'],
  },
  'customer@dipxinh.vn': {
    email: 'customer@dipxinh.vn',
    password: 'Customer@123456',
    role: 'ROLE_CUSTOMER',
    displayName: 'Phạm Khánh Vy (Khách Hàng)',
    shopSlug: 'aurora-boutique',
    shopIds: [],
  },
  'admin@dipxinh.vn': {
    email: 'admin@dipxinh.vn',
    password: 'Admin@123456',
    role: 'ROLE_PLATFORM_ADMIN',
    displayName: 'Quản Trị Viên Sàn',
    shopSlug: 'aurora-boutique',
    shopIds: ['aurora-boutique', 'shop-1', 'shop-2'],
  },
};

const ACCEPTED_OFFLINE_PASSWORDS = new Set([
  '123456',
  'Demo@123',
  'Owner@123456',
  'Manager@123456',
  'Staff@123456',
  'Customer@123456',
  'Admin@123456',
]);

function mapShopRoleCode(roleCode?: 'OWNER' | 'MANAGER' | 'STAFF', fallbackRole: UserRole = 'ROLE_SHOP_OWNER'): UserRole {
  if (roleCode === 'OWNER') return 'ROLE_SHOP_OWNER';
  if (roleCode === 'MANAGER') return 'ROLE_SHOP_MANAGER';
  if (roleCode === 'STAFF') return 'ROLE_SHOP_STAFF';
  return fallbackRole;
}

export const AuthProvider: React.FC<{ children: ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<AuthUser | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  const fetchUserShops = async (): Promise<BackendShopResponse[]> => {
    try {
      const backendShops = await shopApi.getMyShops();
      if (backendShops && backendShops.length > 0) {
        demoStore.syncBackendShops(backendShops);
        setUser((prev) => {
          if (!prev) return null;
          return {
            ...prev,
            shopIds: backendShops.map((s) => s.id),
            currentShopSlug: prev.currentShopSlug || backendShops[0].slug,
          };
        });
      }
      return backendShops || [];
    } catch {
      return [];
    }
  };

  useEffect(() => {
    const restoreSession = async () => {
      try {
        const data = await authApi.refresh();
        if (data?.accessToken && data?.user) {
          tokenManager.setAccessToken(data.accessToken);
          const role = data.user.role || inferRoleFromEmail(data.user.email);

          const authenticatedUser: AuthUser = {
            id: String(data.user.id),
            email: data.user.email,
            displayName: data.user.displayName || data.user.email,
            role,
            shopIds: ['aurora-boutique'],
            currentShopSlug: 'aurora-boutique',
          };

          try {
            const backendShops = await shopApi.getMyShops();
            if (backendShops && backendShops.length > 0) {
              demoStore.syncBackendShops(backendShops);
              authenticatedUser.shopIds = backendShops.map((s) => s.id);
              authenticatedUser.currentShopSlug = backendShops[0].slug;
              authenticatedUser.role = mapShopRoleCode(backendShops[0].roleCode, authenticatedUser.role);
              demoStore.setShop(backendShops[0].id);
            }
          } catch {
            // Keep default local shop if backend shops endpoint is unavailable
          }

          setUser(authenticatedUser);
          demoStore.setRole(mapAuthRoleToDomainRole(authenticatedUser.role));
        }
      } catch {
        setUser(null);
      } finally {
        setIsLoading(false);
      }
    };

    restoreSession();

    const handleUnauthorized = () => {
      setUser(null);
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
      let loginData: LoginResponseDto | null = null;
      try {
        loginData = await authApi.login({ email: trimmedEmail, password });
      } catch (err) {
        const isOfflineFallback =
          err instanceof ApiClientError && (err.isNetworkError || err.status >= 502);
        if (isOfflineFallback) {
          const demoMatch = DEMO_ACCOUNTS[trimmedEmail];
          if (demoMatch && (password === demoMatch.password || ACCEPTED_OFFLINE_PASSWORDS.has(password))) {
            const fallbackUser: AuthUser = {
              id: `demo-${demoMatch.role.toLowerCase()}`,
              email: trimmedEmail,
              displayName: demoMatch.displayName,
              role: demoMatch.role,
              shopIds: demoMatch.shopIds,
              currentShopSlug: demoMatch.shopSlug,
            };
            tokenManager.setAccessToken(`mock-jwt-token-for-${demoMatch.role}`);
            setUser(fallbackUser);
            demoStore.setShop(demoMatch.shopSlug);
            demoStore.setRole(mapAuthRoleToDomainRole(demoMatch.role));
            return fallbackUser;
          }
        }
        throw err;
      }

      if (loginData?.accessToken) {
        tokenManager.setAccessToken(loginData.accessToken);
        const role = loginData.user.role || inferRoleFromEmail(trimmedEmail);

        const authenticatedUser: AuthUser = {
          id: String(loginData.user.id),
          email: loginData.user.email,
          displayName: loginData.user.displayName || trimmedEmail,
          role,
          shopIds: ['aurora-boutique'],
          currentShopSlug: 'aurora-boutique',
        };

        try {
          const backendShops = await shopApi.getMyShops();
          if (backendShops && backendShops.length > 0) {
            demoStore.syncBackendShops(backendShops);
            authenticatedUser.shopIds = backendShops.map((s) => s.id);
            authenticatedUser.currentShopSlug = backendShops[0].slug;
            authenticatedUser.role = mapShopRoleCode(backendShops[0].roleCode, authenticatedUser.role);
            demoStore.setShop(backendShops[0].id);
          }
        } catch {
          // Keep default shop if backend shop fetch fails
        }

        setUser(authenticatedUser);
        demoStore.setRole(mapAuthRoleToDomainRole(authenticatedUser.role));
        return authenticatedUser;
      }

      throw new ApiClientError({ message: 'Phản hồi từ máy chủ không hợp lệ.' });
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
    }
  };

  const switchShop = (shopSlug: string): void => {
    if (!user) return;
    setUser({ ...user, currentShopSlug: shopSlug });
    demoStore.setShop(shopSlug);
  };

  const setDemoRole = (role: UserRole, shopSlug: string = 'aurora-boutique'): void => {
    const demoInfo = Object.values(DEMO_ACCOUNTS).find((acc) => acc.role === role);
    const updatedUser: AuthUser = {
      id: `user-${role.toLowerCase()}`,
      email: demoInfo?.email || `${role.toLowerCase()}@dipxinh.vn`,
      displayName: demoInfo?.displayName || `Người dùng ${role}`,
      role,
      shopIds: ['aurora-boutique', 'shop-1', 'shop-2'],
      currentShopSlug: shopSlug,
    };
    setUser(updatedUser);
    demoStore.setRole(mapAuthRoleToDomainRole(role));
  };

  return (
    <AuthContext.Provider
      value={{
        user,
        isAuthenticated: Boolean(user),
        isLoading,
        login,
        logout,
        switchShop,
        setDemoRole,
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
