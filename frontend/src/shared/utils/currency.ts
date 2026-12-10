const vndFormatter = new Intl.NumberFormat('vi-VN');

/**
 * Formats an integer VND amount (e.g. `1250000` -> `"1.250.000 ₫"`).
 */
export function formatVnd(amount: number | null | undefined, options?: { showSymbol?: boolean }): string {
  const safeValue = typeof amount === 'number' && Number.isFinite(amount) ? Math.round(amount) : 0;
  const formatted = vndFormatter.format(safeValue);
  return options?.showSymbol === false ? formatted : `${formatted} ₫`;
}

/**
 * Formats VND compactly for dense charts or summary chips (e.g. `18500000` -> `"18,5 tr"`).
 */
export function formatCompactVnd(amount: number | null | undefined): string {
  const safeValue = typeof amount === 'number' && Number.isFinite(amount) ? amount : 0;
  const abs = Math.abs(safeValue);
  const sign = safeValue < 0 ? '-' : '';

  if (abs >= 1_000_000_000) {
    return `${sign}${(abs / 1_000_000_000).toFixed(1).replace('.', ',')} tỷ`;
  }
  if (abs >= 1_000_000) {
    const millions = abs / 1_000_000;
    const text = Number.isInteger(millions) ? String(millions) : millions.toFixed(1).replace('.', ',');
    return `${sign}${text} tr`;
  }
  if (abs >= 1_000) {
    return `${sign}${Math.round(abs / 1_000)}k`;
  }
  return formatVnd(safeValue);
}

/**
 * Strips non-digit characters from a formatted VND input string and returns a non-negative integer.
 */
export function parseVndInput(raw: string): number {
  const digits = raw.replace(/[^\d]/g, '');
  if (!digits) return 0;
  const parsed = Number.parseInt(digits, 10);
  return Number.isFinite(parsed) ? parsed : 0;
}
