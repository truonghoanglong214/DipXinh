import { describe, expect, it } from 'vitest';
import { formatCompactVnd, formatVnd, parseVndInput } from './currency';

describe('currency utilities', () => {
  it('formats integer VND with and without symbol', () => {
    expect(formatVnd(1250000)).toBe('1.250.000 ₫');
    expect(formatVnd(1250000, { showSymbol: false })).toBe('1.250.000');
    expect(formatVnd(null)).toBe('0 ₫');
    expect(formatVnd(Number.NaN)).toBe('0 ₫');
  });

  it('formats compact VND labels', () => {
    expect(formatCompactVnd(1_500_000_000)).toBe('1,5 tỷ');
    expect(formatCompactVnd(18_500_000)).toBe('18,5 tr');
    expect(formatCompactVnd(2_000_000)).toBe('2 tr');
    expect(formatCompactVnd(450_000)).toBe('450k');
    expect(formatCompactVnd(-1_200_000)).toBe('-1,2 tr');
  });

  it('parses formatted VND strings into non-negative integers', () => {
    expect(parseVndInput('1.250.000 ₫')).toBe(1250000);
    expect(parseVndInput('')).toBe(0);
    expect(parseVndInput('abc')).toBe(0);
  });
});
