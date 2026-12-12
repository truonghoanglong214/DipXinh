import { apiClient, ApiClientError } from '@/shared/http';
import { demoStore } from '@/devtools/demo-store';
import type {
  BackendShopResponse,
  CreateShopDto,
  ShopSettingsDto,
  SubscriptionQuotaSummary,
} from './tenant.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

export const shopApi = {
  getMyShops: async (): Promise<BackendShopResponse[]> => {
    try {
      return await apiClient.get<BackendShopResponse[]>('/v1/me/shops');
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 401)) {
        return demoStore.getState().shops.map((s) => ({
          id: s.id,
          name: s.name,
          slug: s.slug,
          status: 'ACTIVE',
          ownerUserId: 'demo-owner',
          createdAt: s.trialEndsAt,
          roleCode: 'OWNER',
        }));
      }
      throw err;
    }
  },

  createShop: async (
    data: CreateShopDto,
    meta?: { phone?: string; address?: string; description?: string; accentColor?: string }
  ): Promise<BackendShopResponse> => {
    try {
      const created = await apiClient.post<BackendShopResponse>('/v1/shops', data);
      demoStore.syncBackendShops([created]);
      if (meta) {
        demoStore.updateShopSettings(created.id, {
          phone: meta.phone,
          address: meta.address,
          description: meta.description,
          accentColor: meta.accentColor,
        });
      }
      demoStore.setShop(created.id);
      return created;
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        const fallback = demoStore.createShop({
          name: data.name,
          slug: data.slug,
          phone: meta?.phone || '0901 000 000',
          address: meta?.address || 'TP. Hồ Chí Minh, Việt Nam',
          description:
            meta?.description || 'Cửa hàng bán và cho thuê trang phục sự kiện trên nền tảng DịpXinh.',
          accentColor: meta?.accentColor || '#713F4B',
          plan: 'TRIAL',
          bannerUrl: '/images/demo/hero-fashion-rental.jpg',
        });
        demoStore.setShop(fallback.id);
        return {
          id: fallback.id,
          name: fallback.name,
          slug: fallback.slug,
          status: 'ACTIVE',
          ownerUserId: 'local-user',
          createdAt: new Date().toISOString(),
        };
      }
      throw err;
    }
  },

  getBySlug: async (slug: string): Promise<BackendShopResponse> => {
    return apiClient.get<BackendShopResponse>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}`,
      { skipAuth: true }
    );
  },

  getSettings: async (shopId: string): Promise<ShopSettingsDto> => {
    try {
      return await apiClient.get<ShopSettingsDto>(`/v1/shops/${encodeURIComponent(shopId)}/settings`);
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        const shop = demoStore.getState().shops.find((s) => s.id === shopId) || demoStore.getCurrentShop();
        return {
          currency: 'VND',
          timeZone: 'Asia/Ho_Chi_Minh',
          storeEnabled: true,
          storefrontTheme: JSON.stringify({ primaryColor: shop.accentColor || '#713F4B' }),
          businessHours: JSON.stringify({ open: '09:00', close: '21:00' }),
          bankAccountInfo: '{}',
          postReturnBufferHours: 24,
          lateReturnGraceMinutes: 60,
          shippingFee: 30000,
          freeShippingThreshold: 1000000,
          accentColor: shop.accentColor,
          phone: shop.phone,
          address: shop.address,
          description: shop.description,
        };
      }
      throw err;
    }
  },

  updateSettings: async (shopId: string, patch: Partial<ShopSettingsDto>): Promise<void> => {
    try {
      await apiClient.patch(`/v1/shops/${encodeURIComponent(shopId)}/settings`, patch);
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404)) {
        demoStore.updateShopSettings(shopId, {
          phone: patch.phone,
          address: patch.address,
          description: patch.description,
          accentColor: patch.accentColor,
          turnaroundBufferHours: patch.postReturnBufferHours,
        });
        return;
      }
      throw err;
    }
  },

  getSubscriptionQuota: async (shopIdOrSlug: string): Promise<SubscriptionQuotaSummary> => {
    try {
      return await apiClient.get<SubscriptionQuotaSummary>(
        `/v1/shops/${encodeURIComponent(shopIdOrSlug)}/subscription`
      );
    } catch (err) {
      if (
        DEMO_FALLBACK_ENABLED &&
        err instanceof ApiClientError &&
        (err.isNetworkError || err.status === 404 || err.status === 401 || err.status === 400)
      ) {
        const state = demoStore.getState();
        const shop =
          state.shops.find((s) => s.slug === shopIdOrSlug || s.id === shopIdOrSlug) ||
          demoStore.getCurrentShop();
        const productUsed = state.products.filter((p) => p.shopId === shop.id).length;
        const staffUsed = Math.max(
          1,
          state.staffMembers.filter((m) => m.shopId === shop.id && m.active).length
        );
        const limits =
          shop.plan === 'GROWTH'
            ? { productLimit: 500, staffLimit: 20, planName: 'Gói Chuyên Nghiệp' }
            : shop.plan === 'STARTER'
              ? { productLimit: 200, staffLimit: 8, planName: 'Gói Cơ Bản' }
              : { productLimit: 50, staffLimit: 5, planName: 'Gói Dùng Thử' };

        return {
          planCode: shop.plan,
          planName: limits.planName,
          status: shop.plan === 'TRIAL' ? 'TRIALING' : 'ACTIVE',
          endsAt: shop.trialEndsAt,
          productUsed,
          productLimit: limits.productLimit,
          staffUsed,
          staffLimit: limits.staffLimit,
        };
      }
      throw err;
    }
  },
};
