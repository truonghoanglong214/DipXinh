import { apiClient } from '@/shared/http';
import type {
  CancelOrderPayload,
  ConfirmAdvancePayload,
  CustomerSummaryDto,
  HandoverOrderPayload,
  RentalOrderDto,
  RentalOrderStatus,
  ReturnAndSettlePayload,
  StorefrontOrderPayload,
  UpdateCustomerPayload,
  WalkInOrderPayload,
} from './rental.types';

export const bookingApi = {
  listOrders: async (
    shopId: string,
    filter?: {
      status?: RentalOrderStatus | string;
      search?: string;
      customerId?: string;
      page?: number;
      size?: number;
    }
  ): Promise<RentalOrderDto[]> => {
    return apiClient.get<RentalOrderDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders`,
      {
        params: {
          status: filter?.status || undefined,
          search: filter?.search || undefined,
          customerId: filter?.customerId || undefined,
          page: filter?.page,
          size: filter?.size,
        },
      }
    );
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

  collectDebt: async (
    shopId: string,
    orderId: string,
    payload: { amount: number; paymentMethod?: 'CASH' | 'BANK_TRANSFER'; note?: string },
    idempotencyKey?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/collect-debt`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  swapVariant: async (
    shopId: string,
    orderId: string,
    payload: { orderItemId: string; newVariantId: string; reason?: string }
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/swap-variant`,
      payload
    );
  },

  markNoShow: async (
    shopId: string,
    orderId: string,
    reason?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/mark-no-show`,
      { reason }
    );
  },

  rejectTransfer: async (
    shopId: string,
    orderId: string,
    reason?: string
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-orders/${encodeURIComponent(orderId)}/reject-transfer`,
      { reason }
    );
  },

  searchCustomers: async (shopId: string, query?: string): Promise<CustomerSummaryDto[]> => {
    return apiClient.get<CustomerSummaryDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/customers`,
      { params: { q: query || undefined } }
    );
  },

  updateCustomer: async (
    shopId: string,
    customerId: string,
    payload: UpdateCustomerPayload
  ): Promise<CustomerSummaryDto> => {
    return apiClient.put<CustomerSummaryDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/customers/${encodeURIComponent(customerId)}`,
      payload
    );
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

  cancelMyOrder: async (orderId: string, reason?: string): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/me/rental-orders/${encodeURIComponent(orderId)}/cancel`,
      { reason }
    );
  },

  trackPublicOrder: async (
    slug: string,
    payload: { publicCode: string; customerPhone?: string; trackingToken?: string }
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/rental-orders/track`,
      payload,
      { skipAuth: true }
    );
  },

  reportPublicTransfer: async (
    slug: string,
    publicCode: string,
    payload: { customerPhone?: string; trackingToken?: string; transferProofRef?: string }
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/rental-orders/${encodeURIComponent(publicCode)}/report-transfer`,
      payload,
      { skipAuth: true }
    );
  },

  cancelPublicOrder: async (
    slug: string,
    publicCode: string,
    payload: { customerPhone?: string; trackingToken?: string; reason?: string }
  ): Promise<RentalOrderDto> => {
    return apiClient.post<RentalOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/rental-orders/${encodeURIComponent(publicCode)}/cancel`,
      payload,
      { skipAuth: true }
    );
  },
};
