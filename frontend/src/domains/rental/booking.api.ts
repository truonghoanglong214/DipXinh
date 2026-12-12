import { demoStore } from '@/devtools/demo-store';
import { apiClient, ApiClientError } from '@/shared/http';
import type {
  CancelOrderPayload,
  ConfirmAdvancePayload,
  CustomerSummaryDto,
  HandoverOrderPayload,
  RentalOrderDto,
  RentalOrderStatus,
  ReturnAndSettlePayload,
  StorefrontOrderPayload,
  WalkInOrderPayload,
} from './rental.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

function isFallbackEligible(err: unknown): boolean {
  return (
    DEMO_FALLBACK_ENABLED &&
    err instanceof ApiClientError &&
    (err.isNetworkError || err.status === 404 || err.status === 401 || err.status === 400)
  );
}

function mapDemoOrderStatus(status: string): RentalOrderStatus {
  switch (status) {
    case 'CONFIRMED':
      return 'CONFIRMED';
    case 'ACTIVE':
    case 'IN_PROGRESS':
    case 'PARTIALLY_RETURNED':
      return 'IN_PROGRESS';
    case 'COMPLETED':
      return 'COMPLETED';
    case 'CANCELLED':
      return 'CANCELLED';
    case 'EXPIRED':
      return 'EXPIRED';
    default:
      return 'PENDING_PAYMENT';
  }
}

function mapDemoOrders(shopId: string): RentalOrderDto[] {
  const state = demoStore.getState();
  return state.orders
    .filter((o) => o.shopId === shopId)
    .map((o) => {
      const status = mapDemoOrderStatus(o.status);
      return {
        id: o.id,
        shopId: o.shopId,
        publicCode: o.code,
        status,
        holdStage:
          status === 'CONFIRMED' || status === 'IN_PROGRESS' || status === 'COMPLETED'
            ? 'CONFIRMED'
            : status === 'CANCELLED' || status === 'EXPIRED'
              ? 'RELEASED'
              : o.advancePaid > 0
                ? 'AWAITING_VERIFICATION'
                : 'AWAITING_TRANSFER',
        channel: 'STOREFRONT',
        holdExpiresAt: o.holdExpiresAt,
        pickupAt: o.pickupDate,
        returnDueAt: o.returnDueDate,
        deliveryMethod: o.deliveryMethod === 'LOCAL_DELIVERY' ? 'LOCAL_DELIVERY' : 'IN_STORE',
        returnMethod: 'IN_STORE',
        deliveryAddress: o.customer.address || null,
        deliveryFee: 0,
        alterationNote: o.notes || null,
        accessoriesChecklist: [
          {
            name: 'Quần lụa đi kèm',
            qty: 1,
            handedOver: status === 'IN_PROGRESS' || status === 'COMPLETED',
            returnedOk: status === 'COMPLETED',
          },
          {
            name: 'Mấn đội đầu',
            qty: 1,
            handedOver: status === 'IN_PROGRESS' || status === 'COMPLETED',
            returnedOk: status === 'COMPLETED',
          },
        ],
        rentalAmount: o.rentalTotal,
        advanceRequired: o.advanceRequired || Math.round(o.rentalTotal * 0.3),
        advancePaid: o.advancePaid || 0,
        rentalPaid:
          status === 'IN_PROGRESS' || status === 'COMPLETED'
            ? o.rentalTotal
            : o.advancePaid || 0,
        depositRequired: o.depositRequired,
        depositCollected: o.depositPaid || 0,
        lateFee: 0,
        suggestedLateFee: 0,
        damageFee: o.finalizedIncidentsTotal || 0,
        depositRefunded: o.refundVerified || 0,
        extraChargeCollected: 0,
        createdAt: o.createdAt,
        customer: {
          id: `cust-${o.id}`,
          contactName: o.customer.name,
          contactPhone: o.customer.phone,
          contactEmail: o.customer.email || null,
        },
        items: o.items.map((item, idx) => ({
          id: item.id || `${o.id}-item-${idx}`,
          variantId: item.variantId,
          productId: item.productId,
          productTitle: item.productTitle,
          variantSku: item.variantId,
          sizeLabel: item.size,
          colorLabel: item.color,
          quantity: 1,
          rentalBasePrice: item.rentalPrice,
          rentalBaseDays: 1,
          rentalExtraDayPrice: Math.round(item.rentalPrice * 0.35),
          depositPerUnit: item.depositPrice,
          lineRentalTotal: item.rentalPrice,
          lineDepositTotal: item.depositPrice,
        })),
      };
    });
}

export const bookingApi = {
  listOrders: async (
    shopId: string,
    filter?: { status?: RentalOrderStatus | string; search?: string }
  ): Promise<RentalOrderDto[]> => {
    try {
      return await apiClient.get<RentalOrderDto[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/rental-orders`,
        {
          params: {
            status: filter?.status || undefined,
            search: filter?.search || undefined,
          },
        }
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return mapDemoOrders(shopId);
      }
      throw err;
    }
  },

  getOrderDetail: async (shopId: string, orderId: string): Promise<RentalOrderDto> => {
    return apiClient.get<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}`
    );
  },

  createWalkInOrder: async (
    shopId: string,
    payload: WalkInOrderPayload,
    idempotencyKey?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/walk-in`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  confirmAdvance: async (
    shopId: string,
    orderId: string,
    payload: ConfirmAdvancePayload,
    idempotencyKey?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/confirm-advance`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  handoverOrder: async (
    shopId: string,
    orderId: string,
    payload: HandoverOrderPayload,
    idempotencyKey?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/handover`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  returnAndSettleOrder: async (
    shopId: string,
    orderId: string,
    payload: ReturnAndSettlePayload,
    idempotencyKey?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/return-and-settle`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  releaseBufferEarly: async (shopId: string, orderId: string): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/release-buffer-early`,
      {}
    );
  },

  cancelOrder: async (
    shopId: string,
    orderId: string,
    payload: CancelOrderPayload
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/cancel`,
      payload
    );
  },

  searchCustomers: async (shopId: string, query?: string): Promise<CustomerSummaryDto[]> => {
    try {
      return await apiClient.get<CustomerSummaryDto[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/customers`,
        { params: { q: query || undefined } }
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return demoStore
          .getState()
          .customers.filter((c) => c.shopId === shopId)
          .map((c) => ({
            id: c.id,
            contactName: c.name,
            contactPhone: c.phone,
            contactEmail: c.email || null,
          }));
      }
      throw err;
    }
  },

  createStorefrontOrder: async (
    slug: string,
    payload: StorefrontOrderPayload,
    idempotencyKey?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/rental-orders`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  listMyOrders: async (): Promise<RentalOrderDto[]> => {
    return apiClient.get<RentalOrderDto[]>('/v1/me/rental-orders');
  },

  reportTransfer: async (orderId: string, transferProofRef?: string): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/me/rental-orders/${encodeURIComponent(orderId)}/report-transfer`,
      { transferProofRef }
    );
  },
};
