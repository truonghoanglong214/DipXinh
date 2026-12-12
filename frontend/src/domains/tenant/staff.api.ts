import { demoStore } from '@/devtools/demo-store';
import { apiClient, ApiClientError } from '@/shared/http';
import type { ShopInvitationItem, ShopMemberItem } from './tenant.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

let localInvitations: ShopInvitationItem[] = [];

function isFallbackEligible(err: unknown): boolean {
  return (
    DEMO_FALLBACK_ENABLED &&
    err instanceof ApiClientError &&
    (err.isNetworkError || err.status === 404 || err.status === 401 || err.status === 400)
  );
}

export const staffApi = {
  listMembers: async (shopId: string): Promise<ShopMemberItem[]> => {
    try {
      return await apiClient.get<ShopMemberItem[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/members`
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return demoStore
          .getState()
          .staffMembers.filter((m) => m.shopId === shopId)
          .map((m) => ({
            id: m.id,
            shopId: m.shopId,
            userId: m.id,
            email: m.email,
            displayName: m.name,
            roleCode:
              m.role === 'SHOP_OWNER'
                ? 'OWNER'
                : m.role === 'SHOP_MANAGER'
                  ? 'MANAGER'
                  : 'STAFF',
            roleDisplayName:
              m.role === 'SHOP_OWNER'
                ? 'Chủ cửa hàng'
                : m.role === 'SHOP_MANAGER'
                  ? 'Quản lý'
                  : 'Nhân viên',
            status: m.active ? 'ACTIVE' : 'DISABLED',
            joinedAt: new Date().toISOString(),
          }));
      }
      throw err;
    }
  },

  updateMember: async (
    shopId: string,
    memberId: string,
    payload: { status?: 'ACTIVE' | 'DISABLED'; roleCode?: 'MANAGER' | 'STAFF' }
  ): Promise<ShopMemberItem> => {
    return apiClient.patch<ShopMemberItem>(
      `/v1/shops/${encodeURIComponent(shopId)}/members/${encodeURIComponent(memberId)}`,
      payload
    );
  },

  listInvitations: async (shopId: string): Promise<ShopInvitationItem[]> => {
    try {
      return await apiClient.get<ShopInvitationItem[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/invitations`
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return [...localInvitations];
      }
      throw err;
    }
  },

  inviteStaff: async (
    shopId: string,
    payload: { email: string; roleCode: 'MANAGER' | 'STAFF' }
  ): Promise<ShopInvitationItem> => {
    try {
      return await apiClient.post<ShopInvitationItem>(
        `/v1/shops/${encodeURIComponent(shopId)}/invitations`,
        payload
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        const created: ShopInvitationItem = {
          id: `inv-${Date.now()}`,
          shopId,
          email: payload.email.trim().toLowerCase(),
          roleCode: payload.roleCode,
          status: 'PENDING',
          createdAt: new Date().toISOString(),
          expiresAt: new Date(Date.now() + 72 * 60 * 60 * 1000).toISOString(),
          inviteToken: `demo-token-${Date.now()}`,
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
      if (isFallbackEligible(err)) {
        localInvitations = localInvitations.filter((inv) => inv.id !== invitationId);
        return;
      }
      throw err;
    }
  },
};
