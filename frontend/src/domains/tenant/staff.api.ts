import { apiClient, ApiClientError } from '@/shared/http';
import { demoStore } from '@/devtools/demo-store';
import type { ShopInvitationItem, TenantMember } from './tenant.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

let localInvitations: ShopInvitationItem[] = [];

export const staffApi = {
  listMembers: async (shopId: string): Promise<TenantMember[]> => {
    try {
      return await apiClient.get<TenantMember[]>(`/v1/shops/${encodeURIComponent(shopId)}/members`);
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        return demoStore.getState().staffMembers.filter((m) => m.shopId === shopId);
      }
      throw err;
    }
  },

  listInvitations: async (shopId: string): Promise<ShopInvitationItem[]> => {
    try {
      return await apiClient.get<ShopInvitationItem[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/invitations`
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        return [...localInvitations];
      }
      throw err;
    }
  },

  inviteStaff: async (
    shopId: string,
    payload: { email: string; role: 'SHOP_MANAGER' | 'SHOP_STAFF' }
  ): Promise<ShopInvitationItem> => {
    try {
      return await apiClient.post<ShopInvitationItem>(
        `/v1/shops/${encodeURIComponent(shopId)}/invitations`,
        payload
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        const created: ShopInvitationItem = {
          id: `inv-${Date.now()}`,
          email: payload.email.trim().toLowerCase(),
          role: payload.role,
          status: 'PENDING',
          invitedAt: new Date().toISOString(),
          expiresAt: new Date(Date.now() + 72 * 60 * 60 * 1000).toISOString(),
        };
        localInvitations = [created, ...localInvitations];
        return created;
      }
      throw err;
    }
  },

  revokeInvitation: async (shopId: string, invitationId: string): Promise<void> => {
    try {
      await apiClient.delete(
        `/v1/shops/${encodeURIComponent(shopId)}/invitations/${encodeURIComponent(invitationId)}`
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        localInvitations = localInvitations.filter((inv) => inv.id !== invitationId);
        return;
      }
      throw err;
    }
  },
};
