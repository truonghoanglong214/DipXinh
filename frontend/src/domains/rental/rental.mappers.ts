import type { BadgeTone } from '@/shared/ui';
import type {
  FittingStatus,
  RentalHoldStage,
  RentalOrderItemDto,
  RentalOrderStatus,
} from './rental.types';

export const FITTING_STATUS_META: Record<FittingStatus, { label: string; tone: BadgeTone }> = {
  PENDING: { label: 'Chờ xác nhận', tone: 'warning' },
  CONFIRMED: { label: 'Đã giữ phòng thử', tone: 'info' },
  COMPLETED: { label: 'Đã đến thử', tone: 'success' },
  NO_SHOW: { label: 'Không đến', tone: 'danger' },
  CANCELLED: { label: 'Đã hủy', tone: 'neutral' },
};

export const RENTAL_STATUS_META: Record<
  RentalOrderStatus,
  { label: string; tone: BadgeTone; shortHint: string }
> = {
  PENDING_PAYMENT: {
    label: 'Chờ cọc 30%',
    tone: 'warning',
    shortHint: 'Đang giữ chỗ 15 phút hoặc chờ đối soát chuyển khoản',
  },
  CONFIRMED: {
    label: 'Đã xác nhận',
    tone: 'info',
    shortHint: 'Đã thu cọc 30%, chờ khách nhận đồ',
  },
  IN_PROGRESS: {
    label: 'Đang thuê',
    tone: 'primary',
    shortHint: 'Khách đang giữ trang phục & shop đang giữ tiền cọc',
  },
  SETTLEMENT_PENDING: {
    label: 'Còn công nợ',
    tone: 'warning',
    shortHint: 'Đã trả đồ nhưng còn tiền bồi thường chưa thu đủ',
  },
  COMPLETED: {
    label: 'Hoàn tất',
    tone: 'success',
    shortHint: 'Đã trả đồ & tất toán tiền cọc xong',
  },
  CANCELLED: {
    label: 'Đã hủy',
    tone: 'danger',
    shortHint: 'Đơn đã hủy và nhả tồn kho',
  },
  EXPIRED: {
    label: 'Hết hạn giữ chỗ',
    tone: 'neutral',
    shortHint: 'Quá 15 phút chưa báo chuyển khoản',
  },
};

export const HOLD_STAGE_META: Record<RentalHoldStage, { label: string; tone: BadgeTone }> = {
  AWAITING_TRANSFER: { label: 'Chờ khách CK (15p)', tone: 'warning' },
  AWAITING_VERIFICATION: { label: 'Khách đã báo CK — Chờ duyệt', tone: 'info' },
  CONFIRMED: { label: 'Đã xác nhận cọc', tone: 'success' },
  RELEASED: { label: 'Đã nhả lịch', tone: 'neutral' },
};

export function calculateOneStepSettlement(params: {
  depositCollected: number;
  lateFee: number;
  damageFee: number;
}): { depositRefunded: number; customerMustPayExtra: number } {
  const deposit = Math.max(0, params.depositCollected || 0);
  const penalty = Math.max(0, params.lateFee || 0) + Math.max(0, params.damageFee || 0);
  return {
    depositRefunded: Math.max(0, deposit - penalty),
    customerMustPayExtra: Math.max(0, penalty - deposit),
  };
}

export function suggestLateFee(params: {
  returnDueAt: string;
  returnedAt?: string | Date;
  graceMinutes?: number;
  items: RentalOrderItemDto[];
}): number {
  const dueMs = new Date(params.returnDueAt).getTime();
  const retMs = params.returnedAt ? new Date(params.returnedAt).getTime() : Date.now();
  if (Number.isNaN(dueMs) || Number.isNaN(retMs)) return 0;

  const grace = params.graceMinutes ?? 60;
  const minutesLate = Math.floor((retMs - dueMs) / 60000);
  if (minutesLate <= grace) return 0;

  const lateDays = Math.max(1, Math.ceil((minutesLate - grace) / 1440));
  const extraPerDay = params.items.reduce(
    (sum, item) => sum + (item.rentalExtraDayPrice || 0) * (item.quantity || 1),
    0
  );
  return lateDays * extraPerDay;
}

export function generateIdempotencyKey(prefix: string): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `${prefix}-${crypto.randomUUID()}`;
  }
  return `${prefix}-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}
