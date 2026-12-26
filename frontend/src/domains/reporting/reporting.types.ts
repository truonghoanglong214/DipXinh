export interface NotificationDto {
  id: string;
  shopId: string;
  templateCode: string;
  title: string;
  message: string;
  targetPath: string;
  status: string;
  unread: boolean;
  payload: Record<string, unknown>;
  createdAt: string;
}

export interface NotificationListDto {
  unreadCount: number;
  items: NotificationDto[];
}

export interface TodayRentalTaskDto {
  orderId: string;
  publicCode: string;
  status: string;
  customerName: string;
  customerPhone?: string | null;
  pickupAt: string;
  returnDueAt: string;
  rentalAmount: number;
  depositRequired: number;
}

export interface TodayFittingTaskDto {
  appointmentId: string;
  status: string;
  customerName: string;
  customerPhone?: string | null;
  startsAt: string;
  endsAt: string;
  notes?: string | null;
}

export interface ShopReportSummaryDto {
  shopId: string;
  fromDate: string;
  toDate: string;
  timeZone: string;
  rentalRevenue: number;
  rentalCollected: number;
  lateFeeRevenue: number;
  damageFeeRevenue: number;
  rentalOrdersCount: number;
  saleRevenue: number;
  saleOrdersCount: number;
  totalRevenue: number;
  heldDeposits: number;
  pendingRentalOrders: number;
  pendingSaleOrders: number;
  todayPickups: TodayRentalTaskDto[];
  todayReturns: TodayRentalTaskDto[];
  todayFittings: TodayFittingTaskDto[];
}

export interface TodayDeskDto {
  shopId: string;
  timeZone: string;
  pendingRentalOrders: number;
  pendingSaleOrders: number;
  todayPickups: TodayRentalTaskDto[];
  todayReturns: TodayRentalTaskDto[];
  todayFittings: TodayFittingTaskDto[];
}

export interface PlatformShopDto {
  id: string;
  slug: string;
  name: string;
  status: 'TRIAL' | 'ACTIVE' | 'SUSPENDED' | string;
  ownerUserId: string;
  ownerEmail: string;
  ownerDisplayName: string;
  planCode: string;
  subscriptionStatus?: string;
  subscriptionEndsAt?: string | null;
  staffUsed: number;
  staffLimit: number;
  productUsed: number;
  productLimit: number;
  createdAt: string;
  quotaWarnings?: string[];
}

export type Granularity = 'DAY' | 'WEEK' | 'MONTH';

export interface ShopAnalyticsDto {
  shopId: string;
  fromDate: string;
  toDate: string;
  previousFromDate: string;
  previousToDate: string;
  granularity: Granularity;
  timeZone: string;
  kpis: {
    totalRevenue: number;
    totalRevenueDeltaPercent: number | null;
    rentalRevenue: number;
    rentalRevenueDeltaPercent: number | null;
    saleRevenue: number;
    saleRevenueDeltaPercent: number | null;
    cashIn: number;
    cashOut: number;
    netCashflow: number;
    netCashflowDeltaPercent: number | null;
    heldDeposits: number;
    heldDepositOrdersCount: number;
    depositsDueNext7Days: number;
    pendingReceivables: number;
    totalOrdersCount: number;
    ordersDeltaPercent: number | null;
    averageOrderValue: number;
  };
  timeSeries: Array<{
    bucket: string;
    rentalRevenue: number;
    saleRevenue: number;
    cashIn: number;
    cashOut: number;
    ordersCount: number;
  }>;
  byPaymentMethod: Array<{
    method: 'BANK_TRANSFER' | 'CASH' | string;
    cashIn: number;
    cashOut: number;
    netAmount: number;
    txCount: number;
  }>;
  byChannel: Array<{
    channel: 'STOREFRONT' | 'IN_STORE_POS' | string;
    revenue: number;
    ordersCount: number;
  }>;
  bySource: {
    rentalBase: number;
    lateFee: number;
    damageFee: number;
    sale: number;
  };
  topProducts: Array<{
    productId: string;
    productTitle: string;
    category: 'RENTAL' | 'SALE' | string;
    revenue: number;
    quantity: number;
    ordersCount: number;
  }>;
  depositRiskOrders: Array<{
    orderId: string;
    publicCode: string;
    customerName: string;
    customerPhone: string;
    returnDueAt: string;
    depositHeld: number;
    isOverdue: boolean;
  }>;
}

export type CashflowLedgerTypeFilter = 'ALL' | 'COLLECTION' | 'REFUND' | 'SALE';
export type CashflowLedgerMethodFilter = 'ALL' | 'CASH' | 'BANK_TRANSFER';

export interface CashflowLedgerEntryDto {
  id: string;
  occurredAt: string;
  orderType: 'RENTAL' | 'SALE' | string;
  orderId: string;
  orderCode: string;
  customerName: string;
  direction: 'IN' | 'OUT' | string;
  category:
    | 'ADVANCE'
    | 'RENTAL_BALANCE'
    | 'SECURITY_DEPOSIT'
    | 'EXTRA_CHARGE'
    | 'DEPOSIT_REFUND'
    | 'ADVANCE_REFUND'
    | 'SALE_PAYMENT'
    | string;
  method: 'CASH' | 'BANK_TRANSFER' | string;
  amount: number;
  externalReference?: string | null;
}

export interface CashflowLedgerDto {
  fromDate: string;
  toDate: string;
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  totalIn: number;
  totalOut: number;
  netAmount: number;
  items: CashflowLedgerEntryDto[];
}

export interface PlatformOverviewDto {
  fromDate: string;
  toDate: string;
  granularity: Granularity;
  timeZone: string;
  kpis: {
    totalGmv: number;
    gmvDeltaPercent: number | null;
    rentalGmv: number;
    saleGmv: number;
    totalOrders: number;
    ordersDeltaPercent: number | null;
    rentalOrders: number;
    saleOrders: number;
    totalShops: number;
    activeShops: number;
    trialShops: number;
    suspendedShops: number;
    newShopsInPeriod: number;
    newShopsDeltaPercent: number | null;
    heldDepositsTotal: number;
    outboxPendingCount: number;
    outboxFailedCount: number;
  };
  timeSeries: Array<{
    bucket: string;
    rentalGmv: number;
    saleGmv: number;
    ordersCount: number;
    newShopsCount: number;
  }>;
  planDistribution: Array<{
    planCode: string;
    planName: string;
    shopCount: number;
  }>;
  topShops: Array<{
    shopId: string;
    slug: string;
    name: string;
    status: string;
    planCode: string;
    gmv: number;
    ordersCount: number;
  }>;
  quotaAlerts: Array<{
    shopId: string;
    slug: string;
    name: string;
    planCode: string;
    productUsed: number;
    productLimit: number;
    productUsagePercent: number;
    staffUsed: number;
    staffLimit: number;
    staffUsagePercent: number;
  }>;
}

export interface PlatformShopAnalyticsDto {
  shopId: string;
  slug: string;
  name: string;
  status: string;
  planCode: string;
  ownerEmail: string;
  ownerDisplayName: string;
  createdAt: string;
  productUsed: number;
  productLimit: number;
  staffUsed: number;
  staffLimit: number;
  rentalGmv: number;
  saleGmv: number;
  totalGmv: number;
  rentalOrdersCount: number;
  saleOrdersCount: number;
  heldDeposits: number;
  activeCustomersCount: number;
}

export interface PlatformPlanDto {
  id: string;
  code: string;
  name: string;
  staffLimit: number;
  productLimit: number;
  pricePerMonth: number | null;
  isActive: boolean;
}

export interface OutboxEventDto {
  id: string;
  shopId?: string | null;
  eventType: string;
  status: 'PENDING' | 'PROCESSING' | 'PUBLISHED' | 'FAILED' | string;
  attempts: number;
  createdAt: string;
  nextAttemptAt?: string | null;
  publishedAt?: string | null;
}

export interface OutboxSummaryDto {
  pendingCount: number;
  processingCount: number;
  publishedCount: number;
  failedCount: number;
  items: OutboxEventDto[];
}

export interface AuditLogDto {
  id: string;
  shopId?: string | null;
  shopName?: string | null;
  actorUserId?: string | null;
  actorEmail?: string | null;
  action: string;
  entityType: string;
  entityId?: string | null;
  beforeData?: string | null;
  afterData?: string | null;
  createdAt: string;
}

export interface PlatformUserDto {
  id: string;
  email: string;
  displayName?: string | null;
  status: 'ACTIVE' | 'LOCKED' | 'DISABLED' | string;
  emailVerified: boolean;
  emailVerifiedAt?: string | null;
  ownedShopCount: number;
  activeSessionCount: number;
  isPlatformAdmin: boolean;
  createdAt: string;
}

export interface CreatePlatformPlanInput {
  code: string;
  name: string;
  staffLimit: number;
  productLimit: number;
  pricePerMonth: number;
  isActive: boolean;
}

export interface UpdatePlatformPlanInput {
  name: string;
  staffLimit: number;
  productLimit: number;
  pricePerMonth: number;
  isActive: boolean;
}

export interface ExtendSubscriptionInput {
  addMonths?: number;
  newEndsAt?: string;
  status?: 'ACTIVE' | 'TRIALING';
  reason: string;
}

export interface PlatformBroadcastInput {
  targetScope: 'ALL_ACTIVE_SHOPS' | 'SINGLE_SHOP';
  shopId?: string;
  title: string;
  message: string;
}

export interface PlatformBroadcastResultDto {
  shopCount: number;
  recipientCount: number;
}

export interface SendTestEmailResultDto {
  outboxEventId: string;
  toEmail: string;
  status: string;
}
