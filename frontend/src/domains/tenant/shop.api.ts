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
    return apiClient.get<BackendShopResponse[]>('/v1/me/shops');
  },

  createShop: async (data: CreateShopDto): Promise<BackendShopResponse> => {
    return apiClient.post<BackendShopResponse>('/v1/shops', data);
  },

  getBySlug: async (slug: string): Promise<BackendShopResponse> => {
    return apiClient.get<BackendShopResponse>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}`,
      { skipAuth: true }
    );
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
          turnaroundBufferHours: patch.turnaroundBufferHours,
        });
        return;
      }
      throw err;
    }
  },

  getSubscriptionQuota: async (shopSlugOrId: string): Promise<SubscriptionQuotaSummary> => {
    try {
      return await apiClient.get<SubscriptionQuotaSummary>(
        `/v1/shops/${encodeURIComponent(shopSlugOrId)}/subscription`
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        const state = demoStore.getState();
        const shop =
          state.shops.find((s) => s.slug === shopSlugOrId || s.id === shopSlugOrId) ||
          demoStore.getCurrentShop();
        const shopProductIds = new Set(
          state.products.filter((p) => p.shopId === shop.id).map((p) => p.id)
        );
        const qrUsed = state.rentalUnits.filter(
          (u) => shopProductIds.has(u.productId)
        ).length;
        const staffUsed = Math.max(
          1,
          state.staffMembers.filter((m) => m.shopId === shop.id && m.active).length
        );
        const limits =
          shop.plan === 'GROWTH'
            ? { qrLimit: 500, staffLimit: 20, planName: 'Gói Growth' }
            : shop.plan === 'STARTER'
              ? { qrLimit: 200, staffLimit: 8, planName: 'Gói Starter' }
              : { qrLimit: 50, staffLimit: 3, planName: 'Dùng thử Trial' };

        return {
          planCode: shop.plan,
          planName: limits.planName,
          status: shop.plan === 'TRIAL' ? 'TRIALING' : 'ACTIVE',
          endsAt: shop.trialEndsAt,
          qrUsed,
          qrLimit: limits.qrLimit,
          staffUsed,
          staffLimit: limits.staffLimit,
        };
      }
      throw err;
    }
  },
};
