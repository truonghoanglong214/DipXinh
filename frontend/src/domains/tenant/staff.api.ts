import { apiClient } from '@/shared/http';
import type { ShopInvitationItem, ShopMemberItem } from './tenant.types';

export interface AcceptInvitationResult {
  shopId: string;
  shopSlug: string;
  shopName: string;
  roleCode: 'OWNER' | 'MANAGER' | 'STAFF';
}

export const staffApi = {
  listMembers: async (shopId: string): Promise<ShopMemberItem[]> => {
    return apiClient.get<ShopMemberItem[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/members`
    );
  },

  updateMember: async (
    shopId: string,
    memberId: string,
    payload: { status?: 'ACTIVE' | 'DISABLED'; roleCode?: 'MANAGER' | 'STAFF'; reason?: string }
  ): Promise<ShopMemberItem> => {
    return apiClient.patch<ShopMemberItem>(
      `/v1/shops/${encodeURIComponent(shopId)}/members/${encodeURIComponent(memberId)}`,
      payload
    );
  },

  listInvitations: async (shopId: string): Promise<ShopInvitationItem[]> => {
    return apiClient.get<ShopInvitationItem[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/invitations`
    );
  },

  inviteStaff: async (
    shopId: string,
    payload: { email: string; roleCode: 'MANAGER' | 'STAFF' }
  ): Promise<ShopInvitationItem> => {
    return apiClient.post<ShopInvitationItem>(
      `/v1/shops/${encodeURIComponent(shopId)}/invitations`,
      payload
    );
  },

  revokeInvitation: async (shopId: string, invitationId: string): Promise<void> => {
    await apiClient.delete(
      `/v1/shops/${encodeURIComponent(shopId)}/invitations/${encodeURIComponent(invitationId)}`
    );
  },

  acceptInvitation: async (token: string): Promise<AcceptInvitationResult> => {
    return apiClient.post<AcceptInvitationResult>('/v1/invitations/accept', { token });
  },
};
