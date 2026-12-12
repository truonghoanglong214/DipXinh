import { apiClient, ApiClientError } from '@/shared/http';
import { demoStore } from '@/devtools/demo-store';
import type { PosSalePayload, SaleOrderDto, StorefrontSaleCheckoutPayload } from './sales.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';
const DEMO_SALE_ORDERS_KEY = 'dx_demo_sale_orders_v1';

function readDemoSales(): SaleOrderDto[] {
  try {
    const raw = window.localStorage.getItem(DEMO_SALE_ORDERS_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function writeDemoSales(list: SaleOrderDto[]): void {
  try {
    window.localStorage.setItem(DEMO_SALE_ORDERS_KEY, JSON.stringify(list));
  } catch {
    // ignore
  }
}

function generateIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return `dx-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

function resolveDemoItems(shopId: string, lines: Array<{ variantId: string; quantity: number }>) {
  const products = demoStore.getState().products.filter((p) => p.shopId === shopId);
  return lines.map((line, index) => {
    for (const p of products) {
      const v = p.variants?.find((item) => item.id === line.variantId);
      if (v) {
        const unitSalePrice = p.salePrice || p.rentalPrice || 1200000;
        return {
          id: `demo-sale-item-${Date.now()}-${index}`,
          variantId: v.id,
          productId: p.id,
          productTitle: p.title,
          variantSku: v.id,
          sizeLabel: v.size || 'M',
          colorLabel: v.color || 'Mặc định',
          quantity: line.quantity,
          unitSalePrice,
          lineTotal: unitSalePrice * line.quantity,
        };
      }
    }
    return {
      id: `demo-sale-item-${Date.now()}-${index}`,
      variantId: line.variantId,
      productId: 'demo-prod',
      productTitle: 'Trang phục bán sẵn',
      variantSku: 'SKU-SALE',
      sizeLabel: 'M',
      colorLabel: 'Mặc định',
      quantity: line.quantity,
      unitSalePrice: 1200000,
      lineTotal: 1200000 * line.quantity,
    };
  });
}

export const salesApi = {
  checkoutStorefrontSale: async (
    shopSlug: string,
    payload: StorefrontSaleCheckoutPayload
  ): Promise<SaleOrderDto> => {
    try {
      return await apiClient.post<SaleOrderDto>(
        `/v1/storefront/shops/${encodeURIComponent(shopSlug)}/sale-orders/checkout`,
        payload,
        { headers: { 'Idempotency-Key': generateIdempotencyKey() } }
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        const shop =
          demoStore.getState().shops.find((s) => s.slug === shopSlug) ||
          demoStore.getCurrentShop();
        const items = resolveDemoItems(shop.id, payload.items);
        const subtotal = items.reduce((s, i) => s + i.lineTotal, 0);
        const shippingFee = payload.pickupMethod === 'LOCAL_DELIVERY' && subtotal < 1000000 ? 30000 : 0;
        const created: SaleOrderDto = {
          id: `demo-sale-${Date.now()}`,
          shopId: shop.id,
          shopSlug: shop.slug,
          shopName: shop.name,
          shopBankAccountInfo: '{}',
          publicCode: `DXM-${String(Date.now()).slice(-6)}`,
          channel: 'STOREFRONT',
          status: 'PENDING_PAYMENT',
          pickupMethod: payload.pickupMethod,
          deliveryAddress: payload.deliveryAddress || null,
          customerNote: payload.customerNote || null,
          customer: {
            id: `demo-cust-${Date.now()}`,
            name: payload.customerName,
            phone: payload.customerPhone,
            email: payload.customerEmail || null,
          },
          subtotalAmount: subtotal,
          shippingFee,
          totalAmount: subtotal + shippingFee,
          paidAmount: 0,
          paymentMethod: 'BANK_TRANSFER',
          holdExpiresAt: new Date(Date.now() + 30 * 60 * 1000).toISOString(),
          createdAt: new Date().toISOString(),
          items,
        };
        writeDemoSales([created, ...readDemoSales()]);
        return created;
      }
      throw err;
    }
  },

  listMyOrders: async (): Promise<SaleOrderDto[]> => {
    try {
      return await apiClient.get<SaleOrderDto[]>('/v1/me/sale-orders');
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        return readDemoSales();
      }
      throw err;
    }
  },

  reportTransfer: async (orderId: string, transferProofRef?: string): Promise<SaleOrderDto> => {
    try {
      return await apiClient.post<SaleOrderDto>(
        `/v1/me/sale-orders/${encodeURIComponent(orderId)}/report-transfer`,
        { transferProofRef }
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        const list = readDemoSales();
        const updated = list.map((o) =>
          o.id === orderId
            ? {
                ...o,
                transferReportedAt: new Date().toISOString(),
                transferProofRef: transferProofRef || o.transferProofRef,
              }
            : o
        );
        writeDemoSales(updated);
        const found = updated.find((o) => o.id === orderId);
        if (found) return found;
      }
      throw err;
    }
  },

  listShopOrders: async (
    shopId: string,
    params?: { status?: string; q?: string }
  ): Promise<SaleOrderDto[]> => {
    try {
      const qs = new URLSearchParams();
      if (params?.status && params.status !== 'ALL') qs.set('status', params.status);
      if (params?.q?.trim()) qs.set('q', params.q.trim());
      const suffix = qs.toString() ? `?${qs.toString()}` : '';
      return await apiClient.get<SaleOrderDto[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/sale-orders${suffix}`
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        return readDemoSales().filter((o) => o.shopId === shopId);
      }
      throw err;
    }
  },

  createPosSale: async (shopId: string, payload: PosSalePayload): Promise<SaleOrderDto> => {
    try {
      return await apiClient.post<SaleOrderDto>(
        `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/pos`,
        payload,
        { headers: { 'Idempotency-Key': generateIdempotencyKey() } }
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        const shop =
          demoStore.getState().shops.find((s) => s.id === shopId) ||
          demoStore.getCurrentShop();
        const items = resolveDemoItems(shopId, payload.items);
        const subtotal = items.reduce((s, i) => s + i.lineTotal, 0);
        const now = new Date().toISOString();
        const markCompleted = payload.markCompleted ?? true;
        const created: SaleOrderDto = {
          id: `demo-sale-${Date.now()}`,
          shopId,
          shopSlug: shop.slug,
          shopName: shop.name,
          publicCode: `DXM-${String(Date.now()).slice(-6)}`,
          channel: 'IN_STORE_POS',
          status: markCompleted ? 'COMPLETED' : 'PAID',
          pickupMethod: payload.pickupMethod || 'IN_STORE',
          deliveryAddress: payload.deliveryAddress || null,
          customerNote: payload.customerNote || null,
          customer: {
            id: `demo-cust-${Date.now()}`,
            name: payload.customerName,
            phone: payload.customerPhone,
            email: payload.customerEmail || null,
          },
          subtotalAmount: subtotal,
          shippingFee: 0,
          totalAmount: subtotal,
          paidAmount: subtotal,
          paymentMethod: payload.paymentMethod,
          paidAt: now,
          completedAt: markCompleted ? now : null,
          createdAt: now,
          items,
        };
        writeDemoSales([created, ...readDemoSales()]);
        return created;
      }
      throw err;
    }
  },

  confirmPayment: async (
    shopId: string,
    orderId: string,
    payload?: { paymentMethod?: string; transferProofRef?: string }
  ): Promise<SaleOrderDto> => {
    try {
      return await apiClient.post<SaleOrderDto>(
        `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/confirm-payment`,
        payload || {},
        { headers: { 'Idempotency-Key': generateIdempotencyKey() } }
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        const now = new Date().toISOString();
        const updated = readDemoSales().map((o) =>
          o.id === orderId
            ? {
                ...o,
                status: 'PAID' as const,
                paidAmount: o.totalAmount,
                paidAt: now,
                paymentMethod: payload?.paymentMethod || o.paymentMethod,
              }
            : o
        );
        writeDemoSales(updated);
        const found = updated.find((o) => o.id === orderId);
        if (found) return found;
      }
      throw err;
    }
  },

  completeOrder: async (shopId: string, orderId: string): Promise<SaleOrderDto> => {
    try {
      return await apiClient.post<SaleOrderDto>(
        `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/complete`,
        {}
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        const now = new Date().toISOString();
        const updated = readDemoSales().map((o) =>
          o.id === orderId ? { ...o, status: 'COMPLETED' as const, completedAt: now } : o
        );
        writeDemoSales(updated);
        const found = updated.find((o) => o.id === orderId);
        if (found) return found;
      }
      throw err;
    }
  },

  cancelOrder: async (
    shopId: string,
    orderId: string,
    reason?: string
  ): Promise<SaleOrderDto> => {
    try {
      return await apiClient.post<SaleOrderDto>(
        `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/cancel`,
        { reason }
      );
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && err.isNetworkError) {
        const updated = readDemoSales().map((o) =>
          o.id === orderId
            ? {
                ...o,
                status: 'CANCELLED' as const,
                cancelledAt: new Date().toISOString(),
                cancelReason: reason || 'Hủy đơn bán',
              }
            : o
        );
        writeDemoSales(updated);
        const found = updated.find((o) => o.id === orderId);
        if (found) return found;
      }
      throw err;
    }
  },
};
