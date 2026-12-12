import type { StaffMember, UserRole as DomainRole } from '@/shared/model/domain';

export type ShopLifecycleStatus = 'ACTIVE' | 'RESTRICTED' | 'SUSPENDED';
export type SubscriptionStatus = 'TRIALING' | 'ACTIVE' | 'GRACE_PERIOD' | 'RESTRICTED' | 'SUSPENDED';
export type RentalDurationMode = 'ROLLING_24H' | 'CALENDAR_SLOT';

export interface BackendShopResponse {
  id: string;
  slug: string;
  name: string;
  status: ShopLifecycleStatus;
  ownerUserId: string;
  roleCode?: 'OWNER' | 'MANAGER' | 'STAFF';
  createdAt: string;
}

export interface CreateShopDto {
  name: string;
  slug: string;
}

export interface ShopSettingsDto {
  currency?: string;
  timeZone?: string;
  storeEnabled?: boolean;
  storefrontTheme?: string;
  businessHours?: string;
  bankAccountInfo?: string;
  postReturnBufferHours: number;
  lateReturnGraceMinutes: number;
  shippingFee: number;
  freeShippingThreshold: number | null;
  // Optional UI convenience fields
  phone?: string;
  address?: string;
  description?: string;
  accentColor?: string;
  businessHoursOpen?: string;
  businessHoursClose?: string;
  fittingSlotMinutes?: number;
  fittingCapacity?: number;
  bankAccountName?: string;
  bankAccountNumber?: string;
  bankName?: string;
}

export interface SubscriptionQuotaSummary {
  planCode: 'TRIAL' | 'PRO' | 'STARTER' | 'GROWTH' | string;
  planName: string;
  status: SubscriptionStatus;
  startsAt?: string;
  endsAt: string;
  productUsed: number;
  productLimit: number;
  staffUsed: number;
  staffLimit: number;
}

export interface ShopInvitationItem {
  id: string;
  shopId?: string;
  email: string;
  roleCode: 'MANAGER' | 'STAFF';
  status: 'PENDING' | 'ACCEPTED' | 'REVOKED' | 'EXPIRED';
  createdAt: string;
  expiresAt: string;
  acceptedAt?: string | null;
  inviteToken?: string | null;
}

export interface ShopMemberItem {
  id: string;
  shopId: string;
  userId: string;
  email: string;
  displayName: string;
  roleCode: 'OWNER' | 'MANAGER' | 'STAFF';
  roleDisplayName: string;
  status: 'ACTIVE' | 'DISABLED' | string;
  joinedAt: string;
}

export type TenantMember = ShopMemberItem;
