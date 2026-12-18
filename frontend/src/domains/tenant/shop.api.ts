import { apiClient } from '@/shared/http';
import type {
  BackendShopResponse,
  CreateShopDto,
  ShopSettingsDto,
  SubscriptionQuotaSummary,
} from './tenant.types';

export const shopApi = {
  getMyShops: async (): Promise<BackendShopResponse[]> => {
    return apiClient.get<BackendShopResponse[]>('/v1/me/shops');
  },

  createShop: async (
    data: CreateShopDto,
    _meta?: { phone?: string; address?: string; description?: string; accentColor?: string }
  ): Promise<BackendShopResponse> => {
    return apiClient.post<BackendShopResponse>('/v1/shops', data);
  },

  getBySlug: async (slug: string): Promise<BackendShopResponse> => {
    return apiClient.get<BackendShopResponse>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}`,
      { skipAuth: true }
    );
  },

  getSettings: async (shopId: string): Promise<ShopSettingsDto> => {
    return apiClient.get<ShopSettingsDto>(`/v1/shops/${encodeURIComponent(shopId)}/settings`);
  },

  updateSettings: async (shopId: string, patch: Partial<ShopSettingsDto>): Promise<void> => {
    await apiClient.put(`/v1/shops/${encodeURIComponent(shopId)}/settings`, patch);
  },

  getSubscriptionQuota: async (shopId: string): Promise<SubscriptionQuotaSummary> => {
    return apiClient.get<SubscriptionQuotaSummary>(
      `/v1/shops/${encodeURIComponent(shopId)}/subscription`
    );
  },
};
