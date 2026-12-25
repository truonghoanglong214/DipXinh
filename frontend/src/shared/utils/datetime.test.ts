import { describe, expect, it } from 'vitest';
import { formatCountdownMs, formatDateVi, getLocalDateString } from './datetime';

describe('datetime utilities', () => {
  it('formats countdown timers as MM:SS or HH:MM:SS and clamps negatives', () => {
    expect(formatCountdownMs(15 * 60 * 1000)).toBe('15:00');
    expect(formatCountdownMs((2 * 3600 + 5 * 60 + 9) * 1000)).toBe('02:05:09');
    expect(formatCountdownMs(-5000)).toBe('00:00');
  });

  it('returns fallback for invalid or missing dates', () => {
    expect(formatDateVi(null)).toBe('—');
    expect(formatDateVi('not-a-date', 'N/A')).toBe('N/A');
    expect(formatDateVi('2026-12-25T05:00:00Z')).toContain('25/12/2026');
  });

  it('formats local date string as YYYY-MM-DD', () => {
    expect(getLocalDateString(new Date(2026, 11, 5))).toBe('2026-12-05');
  });
});
