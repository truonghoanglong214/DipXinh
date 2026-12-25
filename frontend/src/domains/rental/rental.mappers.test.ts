import { describe, expect, it } from 'vitest';
import {
  calculateOneStepSettlement,
  generateIdempotencyKey,
  suggestLateFee,
} from './rental.mappers';
import type { RentalOrderItemDto } from './rental.types';

const sampleItems: RentalOrderItemDto[] = [
  {
    id: 'item-1',
    variantId: 'var-1',
    productId: 'prod-1',
    productTitle: 'Áo Dài Sen',
    variantSku: 'AD-S',
    sizeLabel: 'S',
    colorLabel: 'Hồng',
    quantity: 2,
    rentalBasePrice: 400000,
    rentalBaseDays: 3,
    rentalExtraDayPrice: 100000,
    depositPerUnit: 300000,
    lineRentalTotal: 800000,
    lineDepositTotal: 600000,
  },
];

describe('rental.mappers', () => {
  it('calculates one-step deposit settlement refund or extra charge', () => {
    expect(
      calculateOneStepSettlement({ depositCollected: 600000, lateFee: 100000, damageFee: 50000 })
    ).toEqual({ depositRefunded: 450000, customerMustPayExtra: 0 });

    expect(
      calculateOneStepSettlement({ depositCollected: 600000, lateFee: 300000, damageFee: 500000 })
    ).toEqual({ depositRefunded: 0, customerMustPayExtra: 200000 });
  });

  it('applies 60-minute grace window when suggesting late fee', () => {
    const due = '2026-12-25T10:00:00Z';

    expect(
      suggestLateFee({ returnDueAt: due, returnedAt: '2026-12-25T11:00:00Z', graceMinutes: 60, items: sampleItems })
    ).toBe(0);

    // 61 minutes late with qty=2 and extraDayPrice=100,000 -> 1 late day * 200,000
    expect(
      suggestLateFee({ returnDueAt: due, returnedAt: '2026-12-25T11:01:00Z', graceMinutes: 60, items: sampleItems })
    ).toBe(200000);

    // 25h01m late -> 2 late days * 200,000
    expect(
      suggestLateFee({ returnDueAt: due, returnedAt: '2026-12-26T11:01:00Z', graceMinutes: 60, items: sampleItems })
    ).toBe(400000);
  });

  it('generates prefixed idempotency keys', () => {
    const k1 = generateIdempotencyKey('settle');
    const k2 = generateIdempotencyKey('settle');
    expect(k1.startsWith('settle-')).toBe(true);
    expect(k1).not.toBe(k2);
  });
});
