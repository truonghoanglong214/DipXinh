import { apiClient, ApiClientError } from '@/shared/http';
import { demoStore } from '@/devtools/demo-store';
import type {
  NotificationDto,
  NotificationListDto,
  PlatformShopDto,
  ShopReportSummaryDto,
} from './reporting.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

export const reportingApi = {
  listNotifications: async (shopId: string): Promise<NotificationListDto> => {
    try {
      return await apiClient.get<NotificationListDto>(
        `/v1/shops/${encodeURIComponent(shopId)}/notifications`
      );
    } catch (err) {
      if (
        DEMO_FALLBACK_ENABLED &&
        err instanceof ApiClientError &&
        (err.isNetworkError || err.status === 404 || err.status === 401)
      ) {
        const state = demoStore.getState();
        const shop = state.shops.find((s) => s.id === shopId);
        const pendingOrders = state.orders.filter(
          (o) => o.shopId === shopId && (o.status === 'PENDING_REVIEW' || o.status === 'HELD')
        );
        const items: NotificationDto[] = pendingOrders.slice(0, 5).map((o) => ({
          id: `demo-notif-${o.id}`,
          shopId,
          templateCode: 'RENTAL_ORDER_CREATED',
          title: `Đơn thuê #${o.code}`,
          message: `${o.customer.name} đang chờ duyệt cọc giữ chỗ.`,
          targetPath: shop ? `/dashboard/${shop.slug}/orders` : '/dashboard',
          status: 'SENT',
          unread: true,
          payload: {},
          createdAt: o.createdAt,
        }));
        return { unreadCount: items.length, items };
      }
      throw err;
    }
  },

  markNotificationRead: async (shopId: string, notificationId: string): Promise<void> => {
    try {
      await apiClient.post(
        `/v1/shops/${encodeURIComponent(shopId)}/notifications/${encodeURIComponent(notificationId)}/read`,
        {}
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        return;
      }
      throw err;
    }
  },

  markAllNotificationsRead: async (shopId: string): Promise<void> => {
    try {
      await apiClient.post(
        `/v1/shops/${encodeURIComponent(shopId)}/notifications/read-all`,
        {}
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        return;
      }
      throw err;
    }
  },

  getSummary: async (
    shopId: string,
    params?: { from?: string; to?: string }
  ): Promise<ShopReportSummaryDto> => {
    try {
      const qs = new URLSearchParams();
      if (params?.from) qs.set('from', params.from);
      if (params?.to) qs.set('to', params.to);
      const suffix = qs.toString() ? `?${qs.toString()}` : '';
      return await apiClient.get<ShopReportSummaryDto>(
        `/v1/shops/${encodeURIComponent(shopId)}/reports/summary${suffix}`
      );
    } catch (err) {
      if (
        DEMO_FALLBACK_ENABLED &&
        err instanceof ApiClientError &&
        (err.isNetworkError || err.status === 404 || err.status === 401)
      ) {
        const today = new Date().toISOString().slice(0, 10);
        const orders = demoStore.getState().orders.filter((o) => o.shopId === shopId);
        const rentalRevenue = orders
          .filter((o) => o.status !== 'CANCELLED')
          .reduce((sum, o) => sum + (o.rentalTotal || 0), 0);
        const heldDeposits = orders
          .filter((o) => o.status === 'ACTIVE')
          .reduce((sum, o) => sum + (o.depositPaid || 0), 0);

        return {
          shopId,
          fromDate: params?.from || `${today.slice(0, 7)}-01`,
          toDate: params?.to || today,
          timeZone: 'Asia/Ho_Chi_Minh',
          rentalRevenue,
          rentalCollected: rentalRevenue,
          lateFeeRevenue: 0,
          damageFeeRevenue: 0,
          rentalOrdersCount: orders.length,
          saleRevenue: 0,
          saleOrdersCount: 0,
          totalRevenue: rentalRevenue,
          heldDeposits,
          pendingRentalOrders: orders.filter(
            (o) => o.status === 'PENDING_REVIEW' || o.status === 'HELD'
          ).length,
          pendingSaleOrders: 0,
          todayPickups: [],
          todayReturns: [],
          todayFittings: [],
        };
      }
      throw err;
    }
  },

  listPlatformShops: async (): Promise<PlatformShopDto[]> => {
    try {
      return await apiClient.get<PlatformShopDto[]>('/v1/platform/shops');
    } catch (err) {
      if (
        DEMO_FALLBACK_ENABLED &&
        err instanceof ApiClientError &&
        (err.isNetworkError || err.status === 401 || err.status === 403)
      ) {
        const state = demoStore.getState();
        return state.shops.map((s) => ({
          id: s.id,
          slug: s.slug,
          name: s.name,
          status: s.plan === 'TRIAL' ? 'TRIAL' : 'ACTIVE',
          ownerUserId: 'demo-owner',
          ownerEmail: 'owner@dipxinh.vn',
          ownerDisplayName: 'Chủ Cửa Hàng',
          planCode: s.plan,
          staffUsed: state.staffMembers.filter((m) => m.shopId === s.id).length || 1,
          staffLimit: 5,
          productUsed: state.products.filter((p) => p.shopId === s.id).length,
          productLimit: 50,
          createdAt: s.trialEndsAt,
        }));
      }
      throw err;
    }
  },

  updatePlatformShopStatus: async (
    shopId: string,
    status: 'ACTIVE' | 'SUSPENDED'
  ): Promise<PlatformShopDto> => {
    return apiClient.post<PlatformShopDto>(
      `/v1/platform/shops/${encodeURIComponent(shopId)}/status`,
      { status }
    );
  },
};
