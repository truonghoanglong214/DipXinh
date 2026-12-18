import { apiClient, tokenManager } from '@/shared/http';
import type {
  AuditLogDto,
  CashflowLedgerDto,
  CashflowLedgerMethodFilter,
  CashflowLedgerTypeFilter,
  CreatePlatformPlanInput,
  ExtendSubscriptionInput,
  Granularity,
  NotificationListDto,
  OutboxSummaryDto,
  PlatformBroadcastInput,
  PlatformBroadcastResultDto,
  PlatformOverviewDto,
  PlatformPlanDto,
  PlatformShopAnalyticsDto,
  PlatformShopDto,
  PlatformUserDto,
  SendTestEmailResultDto,
  ShopAnalyticsDto,
  ShopReportSummaryDto,
  TodayDeskDto,
  UpdatePlatformPlanInput,
} from './reporting.types';

const rawEnvBase = (
  (import.meta.env.VITE_API_BASE_URL as string | undefined) ||
  (import.meta.env.VITE_API_URL as string | undefined) ||
  ''
).trim();
const BASE_URL = rawEnvBase === '/v1' ? '' : rawEnvBase.replace(/\/+$/, '');

function buildQuery(params: Record<string, string | number | undefined | null>): string {
  const qs = new URLSearchParams();
  for (const [key, val] of Object.entries(params)) {
    if (val !== undefined && val !== null && val !== '') {
      qs.set(key, String(val));
    }
  }
  const str = qs.toString();
  return str ? `?${str}` : '';
}

export const reportingApi = {
  listNotifications: async (shopId: string): Promise<NotificationListDto> => {
    return apiClient.get<NotificationListDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/notifications`
    );
  },

  markNotificationRead: async (shopId: string, notificationId: string): Promise<void> => {
    await apiClient.post(
      `/v1/shops/${encodeURIComponent(shopId)}/notifications/${encodeURIComponent(notificationId)}/read`,
      {}
    );
  },

  markAllNotificationsRead: async (shopId: string): Promise<void> => {
    await apiClient.post(
      `/v1/shops/${encodeURIComponent(shopId)}/notifications/read-all`,
      {}
    );
  },

  getTodayDesk: async (shopId: string): Promise<TodayDeskDto> => {
    return apiClient.get<TodayDeskDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/reports/today-desk`
    );
  },

  getSummary: async (
    shopId: string,
    params?: { from?: string; to?: string }
  ): Promise<ShopReportSummaryDto> => {
    const suffix = buildQuery({ from: params?.from, to: params?.to });
    return apiClient.get<ShopReportSummaryDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/reports/summary${suffix}`
    );
  },

  getShopAnalytics: async (
    shopId: string,
    params?: { from?: string; to?: string; granularity?: Granularity }
  ): Promise<ShopAnalyticsDto> => {
    const suffix = buildQuery({
      from: params?.from,
      to: params?.to,
      granularity: params?.granularity,
    });
    return apiClient.get<ShopAnalyticsDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/reports/analytics${suffix}`
    );
  },

  getCashflowLedger: async (
    shopId: string,
    params?: {
      from?: string;
      to?: string;
      type?: CashflowLedgerTypeFilter;
      method?: CashflowLedgerMethodFilter;
      q?: string;
      page?: number;
      size?: number;
    }
  ): Promise<CashflowLedgerDto> => {
    const suffix = buildQuery({
      from: params?.from,
      to: params?.to,
      type: params?.type,
      method: params?.method,
      q: params?.q,
      page: params?.page,
      size: params?.size,
    });
    return apiClient.get<CashflowLedgerDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/reports/cashflow-ledger${suffix}`
    );
  },

  downloadCashflowLedgerCsv: async (
    shopId: string,
    params?: {
      from?: string;
      to?: string;
      type?: CashflowLedgerTypeFilter;
      method?: CashflowLedgerMethodFilter;
      q?: string;
    }
  ): Promise<void> => {
    const suffix = buildQuery({
      from: params?.from,
      to: params?.to,
      type: params?.type,
      method: params?.method,
      q: params?.q,
    });
    const url = `${BASE_URL}/v1/shops/${encodeURIComponent(shopId)}/reports/cashflow-ledger/export${suffix}`;
    const token = tokenManager.getAccessToken();
    const res = await fetch(url, {
      method: 'GET',
      credentials: 'include',
      headers: token ? { Authorization: `Bearer ${token}` } : undefined,
    });
    if (!res.ok) {
      throw new Error(`Không thể xuất file CSV (HTTP ${res.status})`);
    }
    const blob = await res.blob();
    const disposition = res.headers.get('Content-Disposition') || '';
    const match = disposition.match(/filename="([^"]+)"/);
    const filename = match?.[1] || `so-quy-${params?.from || 'report'}.csv`;

    const objectUrl = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = objectUrl;
    link.download = filename;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(objectUrl);
  },

  listPlatformShops: async (): Promise<PlatformShopDto[]> => {
    return apiClient.get<PlatformShopDto[]>('/v1/platform/shops');
  },

  updatePlatformShopStatus: async (
    shopId: string,
    status: 'ACTIVE' | 'SUSPENDED',
    reason?: string
  ): Promise<PlatformShopDto> => {
    return apiClient.post<PlatformShopDto>(
      `/v1/platform/shops/${encodeURIComponent(shopId)}/status`,
      { status, reason }
    );
  },

  getPlatformOverview: async (params?: {
    from?: string;
    to?: string;
    granularity?: Granularity;
  }): Promise<PlatformOverviewDto> => {
    const suffix = buildQuery({
      from: params?.from,
      to: params?.to,
      granularity: params?.granularity,
    });
    return apiClient.get<PlatformOverviewDto>(`/v1/platform/reports/overview${suffix}`);
  },

  getPlatformShopAnalytics: async (
    shopId: string,
    params?: { from?: string; to?: string }
  ): Promise<PlatformShopAnalyticsDto> => {
    const suffix = buildQuery({ from: params?.from, to: params?.to });
    return apiClient.get<PlatformShopAnalyticsDto>(
      `/v1/platform/reports/shops/${encodeURIComponent(shopId)}${suffix}`
    );
  },

  listPublicPlans: async (): Promise<PlatformPlanDto[]> => {
    return apiClient.get<PlatformPlanDto[]>('/v1/public/plans');
  },

  listPlatformPlans: async (): Promise<PlatformPlanDto[]> => {
    return apiClient.get<PlatformPlanDto[]>('/v1/platform/plans');
  },

  updatePlatformShopPlan: async (
    shopId: string,
    planCode: string,
    reason?: string
  ): Promise<PlatformShopDto> => {
    return apiClient.post<PlatformShopDto>(
      `/v1/platform/shops/${encodeURIComponent(shopId)}/plan`,
      { planCode, reason }
    );
  },

  getPlatformOutbox: async (params?: {
    status?: 'ALL' | 'PENDING' | 'PROCESSING' | 'PUBLISHED' | 'FAILED';
    limit?: number;
  }): Promise<OutboxSummaryDto> => {
    const suffix = buildQuery({ status: params?.status, limit: params?.limit });
    return apiClient.get<OutboxSummaryDto>(`/v1/platform/system/outbox${suffix}`);
  },

  retryPlatformOutboxEvent: async (eventId: string): Promise<void> => {
    await apiClient.post(
      `/v1/platform/system/outbox/${encodeURIComponent(eventId)}/retry`,
      {}
    );
  },

  getPlatformAuditLogs: async (limit = 50): Promise<AuditLogDto[]> => {
    const suffix = buildQuery({ limit });
    return apiClient.get<AuditLogDto[]>(`/v1/platform/system/audit-logs${suffix}`);
  },

  listPlatformUsers: async (params?: {
    query?: string;
    status?: string;
    limit?: number;
  }): Promise<PlatformUserDto[]> => {
    const suffix = buildQuery({
      query: params?.query,
      status: params?.status,
      limit: params?.limit,
    });
    return apiClient.get<PlatformUserDto[]>(`/v1/platform/users${suffix}`);
  },

  verifyPlatformUserEmail: async (userId: string): Promise<PlatformUserDto> => {
    return apiClient.post<PlatformUserDto>(
      `/v1/platform/users/${encodeURIComponent(userId)}/verify-email`,
      {}
    );
  },

  updatePlatformUserStatus: async (
    userId: string,
    status: 'ACTIVE' | 'LOCKED' | 'DISABLED',
    reason: string
  ): Promise<PlatformUserDto> => {
    return apiClient.post<PlatformUserDto>(
      `/v1/platform/users/${encodeURIComponent(userId)}/status`,
      { status, reason }
    );
  },

  revokePlatformUserSessions: async (userId: string, reason: string): Promise<void> => {
    await apiClient.post(
      `/v1/platform/users/${encodeURIComponent(userId)}/logout-all`,
      { reason }
    );
  },

  createPlatformPlan: async (input: CreatePlatformPlanInput): Promise<PlatformPlanDto> => {
    return apiClient.post<PlatformPlanDto>('/v1/platform/plans', input);
  },

  updatePlatformPlan: async (
    planId: string,
    input: UpdatePlatformPlanInput
  ): Promise<PlatformPlanDto> => {
    return apiClient.put<PlatformPlanDto>(
      `/v1/platform/plans/${encodeURIComponent(planId)}`,
      input
    );
  },

  extendPlatformShopSubscription: async (
    shopId: string,
    input: ExtendSubscriptionInput
  ): Promise<PlatformShopDto> => {
    return apiClient.post<PlatformShopDto>(
      `/v1/platform/shops/${encodeURIComponent(shopId)}/subscription/extend`,
      input
    );
  },

  broadcastPlatformAnnouncement: async (
    input: PlatformBroadcastInput
  ): Promise<PlatformBroadcastResultDto> => {
    return apiClient.post<PlatformBroadcastResultDto>(
      '/v1/platform/notifications/broadcast',
      input
    );
  },

  sendPlatformTestEmail: async (toEmail: string): Promise<SendTestEmailResultDto> => {
    return apiClient.post<SendTestEmailResultDto>('/v1/platform/system/test-email', {
      toEmail,
    });
  },
};
