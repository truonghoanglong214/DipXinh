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

export interface PlatformShopDto {
  id: string;
  slug: string;
  name: string;
  status: 'TRIAL' | 'ACTIVE' | 'SUSPENDED' | string;
  ownerUserId: string;
  ownerEmail: string;
  ownerDisplayName: string;
  planCode: string;
  staffUsed: number;
  staffLimit: number;
  productUsed: number;
  productLimit: number;
  createdAt: string;
}
