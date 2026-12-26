export type RentalOrderStatus =
  | 'PENDING_PAYMENT'
  | 'CONFIRMED'
  | 'IN_PROGRESS'
  | 'SETTLEMENT_PENDING'
  | 'COMPLETED'
  | 'CANCELLED'
  | 'EXPIRED';

export type RentalHoldStage =
  | 'AWAITING_TRANSFER'
  | 'AWAITING_VERIFICATION'
  | 'CONFIRMED'
  | 'RELEASED';

export type OrderChannel = 'STOREFRONT' | 'IN_STORE_POS';

export interface AccessoryCheckItem {
  name: string;
  qty: number;
  handedOver: boolean;
  returnedOk: boolean;
}

export interface CustomerSummaryDto {
  id: string;
  userId?: string | null;
  contactName: string;
  contactPhone?: string | null;
  contactEmail?: string | null;
  measurements?: string | null;
  crmNotes?: string | null;
  riskFlag?: 'NONE' | 'VIP' | 'WATCHLIST' | 'BLACKLIST' | string | null;
}

export interface UpdateCustomerPayload {
  contactName: string;
  contactPhone: string;
  contactEmail?: string;
  measurements?: string;
  crmNotes?: string;
  riskFlag?: string;
}

export interface AssignedUnitDto {
  unitId: string;
  unitCode: string;
  physicalCondition: string;
  returnCondition?: string | null;
}

export interface RentalOrderItemDto {
  id: string;
  variantId: string;
  productId?: string | null;
  productTitle: string;
  variantSku?: string | null;
  sizeLabel?: string | null;
  colorLabel?: string | null;
  quantity: number;
  rentalBasePrice: number;
  rentalBaseDays: number;
  rentalExtraDayPrice: number;
  depositPerUnit: number;
  lineRentalTotal: number;
  lineDepositTotal: number;
  assignedUnits?: AssignedUnitDto[];
}

export interface RentalOrderDto {
  id: string;
  shopId: string;
  shopName?: string | null;
  shopSlug?: string | null;
  publicCode: string;
  trackingToken?: string | null;
  status: RentalOrderStatus;
  holdStage: RentalHoldStage;
  channel: OrderChannel;
  holdExpiresAt?: string | null;
  verificationExpiresAt?: string | null;
  transferReportedAt?: string | null;
  transferProofRef?: string | null;
  pickupAt: string;
  returnDueAt: string;
  blockEndAt?: string | null;
  deliveryMethod: 'IN_STORE' | 'LOCAL_DELIVERY' | string;
  returnMethod: 'IN_STORE' | 'LOCAL_COLLECTION' | string;
  deliveryAddress?: string | null;
  deliveryFee: number;
  alterationNote?: string | null;
  accessoriesChecklist: AccessoryCheckItem[];
  rentalAmount: number;
  advanceRequired: number;
  advancePaid: number;
  rentalPaid: number;
  depositRequired: number;
  depositCollected: number;
  lateFee: number;
  suggestedLateFee: number;
  damageFee: number;
  depositRefunded: number;
  extraChargeCollected: number;
  extraChargeDue?: number;
  settlementNote?: string | null;
  createdAt: string;
  confirmedAt?: string | null;
  handedOverAt?: string | null;
  returnedAt?: string | null;
  settledAt?: string | null;
  cancelledAt?: string | null;
  cancelReason?: string | null;
  bufferReleasedAt?: string | null;
  noShowNotifiedAt?: string | null;
  bankAccountInfo?: string | null;
  customer: CustomerSummaryDto | null;
  items: RentalOrderItemDto[];
}

export interface WalkInOrderPayload {
  customerName: string;
  customerPhone: string;
  customerEmail?: string;
  pickupAt: string;
  returnDueAt: string;
  pickupMethod?: 'IN_STORE' | 'LOCAL_DELIVERY';
  returnMethod?: 'IN_STORE' | 'LOCAL_COLLECTION';
  deliveryAddress?: string;
  deliveryFee?: number;
  alterationNote?: string;
  advancePaidImmediately: boolean;
  paymentMethod?: 'CASH' | 'BANK_TRANSFER';
  items: Array<{ variantId: string; quantity: number }>;
}

export interface StorefrontOrderPayload {
  customerName: string;
  customerPhone: string;
  customerEmail?: string;
  pickupAt: string;
  returnDueAt: string;
  pickupMethod?: 'IN_STORE' | 'LOCAL_DELIVERY';
  returnMethod?: 'IN_STORE' | 'LOCAL_COLLECTION';
  deliveryAddress?: string;
  alterationNote?: string;
  acceptedTerms?: boolean;
  items: Array<{ variantId: string; quantity: number }>;
}

export interface ConfirmAdvancePayload {
  paymentMethod?: 'CASH' | 'BANK_TRANSFER';
  externalReference?: string;
}

export interface HandoverOrderPayload {
  paymentMethod?: 'CASH' | 'BANK_TRANSFER';
  depositCollected?: number;
  accessoriesChecklist?: AccessoryCheckItem[];
  unitAssignments?: Array<{
    orderItemId?: string;
    variantId?: string;
    rentalUnitIds: string[];
  }>;
}

export interface ReturnAndSettlePayload {
  lateFee?: number;
  damageFee?: number;
  extraChargePaidNow?: number;
  settlementNote?: string;
  refundMethod?: 'CASH' | 'BANK_TRANSFER';
  extraChargeMethod?: 'CASH' | 'BANK_TRANSFER';
  accessoriesChecklist?: AccessoryCheckItem[];
  unitOutcomes?: Array<{
    rentalUnitId: string;
    returnCondition: string;
    notes?: string;
  }>;
}

export interface CancelOrderPayload {
  reason?: string;
  refundAdvance?: boolean;
  refundMethod?: 'CASH' | 'BANK_TRANSFER';
}

export type FittingStatus = 'PENDING' | 'CONFIRMED' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

export interface FittingSlotDto {
  startsAt: string;
  endsAt: string;
  label: string;
  capacity: number;
  bookedCount: number;
  remainingSeats: number;
  isPast: boolean;
  isAvailable: boolean;
}

export interface FittingSlotsDayDto {
  date: string;
  slotMinutes: number;
  capacity: number;
  timeZone: string;
  slots: FittingSlotDto[];
}

export interface FittingAppointmentDto {
  id: string;
  shopId: string;
  shopName: string;
  startsAt: string;
  endsAt: string;
  status: FittingStatus;
  notes?: string | null;
  customer: {
    id: string;
    contactName: string;
    contactPhone?: string | null;
    contactEmail?: string | null;
  } | null;
  items: Array<{
    variantId: string;
    productId?: string | null;
    productTitle: string;
    variantSku?: string | null;
    sizeLabel?: string | null;
    colorLabel?: string | null;
    hasAvailabilityConflict?: boolean;
  }>;
}

export interface BookFittingPayload {
  startsAt: string;
  customerName: string;
  customerPhone: string;
  customerEmail?: string;
  variantIds?: string[];
  notes?: string;
}

export interface FittingPolicyDto {
  slotMinutes: number;
  capacity: number;
  bufferMinutes: number;
}
