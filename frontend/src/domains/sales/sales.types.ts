export type SaleOrderStatus =
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'EXPIRED';

export type SaleChannel = 'STOREFRONT' | 'IN_STORE_POS';

export interface SaleCartItem {
  variantId: string;
  productId: string;
  productTitle: string;
  variantSku?: string | null;
  sizeLabel?: string | null;
  colorLabel?: string | null;
  imageUrl?: string | null;
  unitSalePrice: number;
  quantity: number;
}

export interface SaleOrderItemDto {
  id: string;
  variantId: string;
  productId: string;
  productTitle: string;
  variantSku?: string | null;
  sizeLabel?: string | null;
  colorLabel?: string | null;
  quantity: number;
  refundedQuantity?: number;
  unitSalePrice: number;
  lineTotal: number;
}

export interface SaleOrderDto {
  id: string;
  shopId: string;
  shopSlug?: string | null;
  shopName?: string | null;
  shopBankAccountInfo?: string | null;
  publicCode: string;
  trackingToken?: string | null;
  channel: SaleChannel;
  status: SaleOrderStatus;
  pickupMethod: 'IN_STORE' | 'LOCAL_DELIVERY' | string;
  deliveryAddress?: string | null;
  customerNote?: string | null;
  customer?: {
    id: string;
    name: string;
    phone?: string | null;
    email?: string | null;
  } | null;
  subtotalAmount: number;
  shippingFee: number;
  totalAmount: number;
  paidAmount: number;
  paymentMethod: 'CASH' | 'BANK_TRANSFER' | 'COD' | string;
  holdExpiresAt?: string | null;
  transferReportedAt?: string | null;
  transferProofRef?: string | null;
  codConfirmedAt?: string | null;
  paidAt?: string | null;
  completedAt?: string | null;
  cancelledAt?: string | null;
  cancelReason?: string | null;
  refundedAmount?: number;
  refundedAt?: string | null;
  refundMethod?: string | null;
  createdAt: string;
  items: SaleOrderItemDto[];
}

export interface StorefrontSaleCheckoutPayload {
  customerName: string;
  customerPhone: string;
  customerEmail?: string;
  paymentMethod?: 'BANK_TRANSFER' | 'COD';
  pickupMethod: 'IN_STORE' | 'LOCAL_DELIVERY';
  deliveryAddress?: string;
  customerNote?: string;
  items: Array<{ variantId: string; quantity: number }>;
}

export interface PosSalePayload {
  customerName: string;
  customerPhone: string;
  customerEmail?: string;
  pickupMethod?: 'IN_STORE' | 'LOCAL_DELIVERY';
  deliveryAddress?: string;
  customerNote?: string;
  paymentMethod: 'CASH' | 'BANK_TRANSFER';
  markCompleted?: boolean;
  items: Array<{ variantId: string; quantity: number }>;
}

export const SALE_STATUS_META: Record<
  SaleOrderStatus,
  { label: string; tone: 'warning' | 'info' | 'success' | 'danger' | 'neutral' }
> = {
  PENDING_PAYMENT: { label: 'Chờ thanh toán', tone: 'warning' },
  PAID: { label: 'Đã thanh toán', tone: 'info' },
  COMPLETED: { label: 'Đã giao hàng', tone: 'success' },
  CANCELLED: { label: 'Đã hủy', tone: 'danger' },
  EXPIRED: { label: 'Hết hạn giữ', tone: 'neutral' },
};
