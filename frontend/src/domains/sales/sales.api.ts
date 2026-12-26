import { apiClient } from '@/shared/http';
import type { PosSalePayload, SaleOrderDto, StorefrontSaleCheckoutPayload } from './sales.types';

export const salesApi = {
  checkoutStorefrontSale: async (
    shopSlug: string,
    payload: StorefrontSaleCheckoutPayload,
    idempotencyKey?: string
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(shopSlug)}/sale-orders/checkout`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  listMyOrders: async (): Promise<SaleOrderDto[]> => {
    return apiClient.get<SaleOrderDto[]>('/v1/me/sale-orders');
  },

  reportTransfer: async (orderId: string, transferProofRef?: string): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/me/sale-orders/${encodeURIComponent(orderId)}/report-transfer`,
      { transferProofRef }
    );
  },

  cancelMyOrder: async (orderId: string, reason?: string): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/me/sale-orders/${encodeURIComponent(orderId)}/cancel`,
      { reason }
    );
  },

  trackPublicOrder: async (
    slug: string,
    payload: { publicCode: string; customerPhone?: string; trackingToken?: string }
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/sale-orders/track`,
      payload,
      { skipAuth: true }
    );
  },

  reportPublicTransfer: async (
    slug: string,
    publicCode: string,
    payload: { customerPhone?: string; trackingToken?: string; transferProofRef?: string }
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/sale-orders/${encodeURIComponent(publicCode)}/report-transfer`,
      payload,
      { skipAuth: true }
    );
  },

  cancelPublicOrder: async (
    slug: string,
    publicCode: string,
    payload: { customerPhone?: string; trackingToken?: string; reason?: string }
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/sale-orders/${encodeURIComponent(publicCode)}/cancel`,
      payload,
      { skipAuth: true }
    );
  },

  listShopOrders: async (
    shopId: string,
    params?: { status?: string; q?: string; customerId?: string; page?: number; size?: number }
  ): Promise<SaleOrderDto[]> => {
    const qs = new URLSearchParams();
    if (params?.status && params.status !== 'ALL') qs.set('status', params.status);
    if (params?.q?.trim()) qs.set('q', params.q.trim());
    if (params?.customerId) qs.set('customerId', params.customerId);
    if (params?.page !== undefined) qs.set('page', String(params.page));
    if (params?.size !== undefined) qs.set('size', String(params.size));
    const suffix = qs.toString() ? `?${qs.toString()}` : '';
    return apiClient.get<SaleOrderDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/sale-orders${suffix}`
    );
  },

  createPosSale: async (
    shopId: string,
    payload: PosSalePayload,
    idempotencyKey?: string
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/pos`,
      payload,
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  confirmPayment: async (
    shopId: string,
    orderId: string,
    payload?: { paymentMethod?: string; transferProofRef?: string },
    idempotencyKey?: string
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/confirm-payment`,
      payload || {},
      { headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined }
    );
  },

  confirmCod: async (shopId: string, orderId: string): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/confirm-cod`,
      {}
    );
  },

  completeOrder: async (shopId: string, orderId: string): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/complete`,
      {}
    );
  },

  refundItems: async (
    shopId: string,
    orderId: string,
    payload: {
      items: Array<{ orderItemId: string; quantity: number; restock?: boolean }>;
      refundShipping?: boolean;
      refundMethod?: 'CASH' | 'BANK_TRANSFER';
      reason?: string;
      overrideReturnWindow?: boolean;
    }
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/refund-items`,
      payload
    );
  },

  cancelOrder: async (
    shopId: string,
    orderId: string,
    reason?: string,
    refundMethod?: 'CASH' | 'BANK_TRANSFER'
  ): Promise<SaleOrderDto> => {
    return apiClient.post<SaleOrderDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/sale-orders/${encodeURIComponent(orderId)}/cancel`,
      { reason, refundMethod }
    );
  },
};
