export type ShopLifecycleStatus = 'ACTIVE' | 'RESTRICTED' | 'SUSPENDED';
export type SubscriptionStatus = 'TRIALING' | 'ACTIVE' | 'GRACE_PERIOD' | 'RESTRICTED' | 'SUSPENDED';
export type RentalDurationMode = 'ROLLING_24H' | 'CALENDAR_SLOT';

export interface Shop {
  id: string;
  name: string;
  slug: string;
  phone: string;
  address: string;
  plan: 'TRIAL' | 'STARTER' | 'GROWTH' | 'PRO';
  trialEndsAt: string;
  accentColor: string;
  logoUrl?: string;
  bannerUrl?: string;
  tagline?: string;
  heroBadge?: string;
  heroTitle?: string;
  heroSubtitle?: string;
  heroImageUrl?: string;
  announcement?: string;
  openTime?: string;
  closeTime?: string;
  description: string;
  status?: ShopLifecycleStatus;
  timeZone?: string;
  businessHours?: string;
  postReturnBufferHours?: number;
  lateReturnGraceMinutes?: number;
  shippingFee?: number;
  freeShippingThreshold?: number | null;
  bankConfigured?: boolean;
}

export interface BackendShopResponse {
  id: string;
  slug: string;
  name: string;
  status: ShopLifecycleStatus;
  ownerUserId?: string;
  roleCode?: 'OWNER' | 'MANAGER' | 'STAFF';
  createdAt?: string;
  timeZone?: string;
  storefrontTheme?: string;
  businessHours?: string;
  postReturnBufferHours?: number;
  lateReturnGraceMinutes?: number;
  shippingFee?: number;
  freeShippingThreshold?: number | null;
  bankConfigured?: boolean;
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
  verificationHoldHours?: number;
  codConfirmationHours?: number;
  pickupNoShowHours?: number;
  saleReturnWindowDays?: number;
  shippingFee: number;
  freeShippingThreshold: number | null;
  aiStylistEnabled?: boolean;
  aiStylistPersona?: string | null;
  aiMonthlyTurnLimit?: number;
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

export function mapBackendShopToShop(bShop: BackendShopResponse): Shop {
  let theme: Record<string, string> = {};
  if (bShop.storefrontTheme) {
    try {
      theme = JSON.parse(bShop.storefrontTheme) as Record<string, string>;
    } catch {
      theme = {};
    }
  }
  let hours: Record<string, string> = {};
  if (bShop.businessHours) {
    try {
      hours = JSON.parse(bShop.businessHours) as Record<string, string>;
    } catch {
      hours = {};
    }
  }
  return {
    id: bShop.id,
    name: bShop.name,
    slug: bShop.slug,
    phone: theme.phone || '',
    address: theme.address || '',
    plan: 'TRIAL',
    trialEndsAt: bShop.createdAt || new Date().toISOString(),
    accentColor: theme.accentColor || theme.primaryColor || '#713F4B',
    logoUrl: theme.logoUrl,
    bannerUrl: theme.bannerUrl,
    tagline: theme.tagline || undefined,
    heroBadge: theme.heroBadge || undefined,
    heroTitle: theme.heroTitle || undefined,
    heroSubtitle: theme.heroSubtitle || undefined,
    heroImageUrl: theme.heroImageUrl || undefined,
    announcement: theme.announcement || undefined,
    openTime: hours.open || undefined,
    closeTime: hours.close || undefined,
    description: theme.description || 'Cửa hàng cho thuê & bán trang phục thiết kế.',
    status: bShop.status,
    timeZone: bShop.timeZone,
    businessHours: bShop.businessHours,
    postReturnBufferHours: bShop.postReturnBufferHours,
    lateReturnGraceMinutes: bShop.lateReturnGraceMinutes,
    shippingFee: bShop.shippingFee,
    freeShippingThreshold: bShop.freeShippingThreshold,
    bankConfigured: bShop.bankConfigured,
  };
}
