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
  createdAt: string;
}

export interface CreateShopDto {
  name: string;
  slug: string;
}

export interface ShopSettingsDto {
  phone: string;
  address: string;
  description: string;
  accentColor: string;
  businessHoursOpen: string; // HH:mm e.g. "08:30"
  businessHoursClose: string; // HH:mm e.g. "21:30"
  // Rules 1A–8A operational configuration
  verificationSlaMinutes: number; // 1A default 180
  autoHoldMaxItems: number; // 2A default 5
  pickupNoShowHours: number; // 3A default 6
  durationMode: RentalDurationMode; // 4A
  lateReturnGraceMinutes: number; // 4A default 60
  turnaroundBufferHours: number; // R6A default 24
  alterationPreBufferHours: number; // 8A default 24
  managerEarlyRefundCap: number; // 5A / X1C (VND)
  fittingSlotMinutes: number; // 8A default 30
  localDeliveryFee: number; // S6A
  freeShippingThreshold: number; // S6A
  bankAccountName?: string;
  bankAccountNumber?: string;
  bankName?: string;
}

export interface SubscriptionQuotaSummary {
  planCode: 'TRIAL' | 'STARTER' | 'GROWTH';
  planName: string;
  status: SubscriptionStatus;
  endsAt: string;
  qrUsed: number;
  qrLimit: number;
  staffUsed: number;
  staffLimit: number;
}

export interface ShopInvitationItem {
  id: string;
  email: string;
  role: Extract<DomainRole, 'SHOP_MANAGER' | 'SHOP_STAFF'>;
  status: 'PENDING' | 'ACCEPTED' | 'REVOKED' | 'EXPIRED';
  invitedAt: string;
  expiresAt: string;
}

export type TenantMember = StaffMember;
