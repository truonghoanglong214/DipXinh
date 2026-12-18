import type React from 'react';

const HEX_SHORT_RE = /^#?([0-9a-f]{3})$/i;
const HEX_FULL_RE = /^#?([0-9a-f]{6})$/i;

export const DEFAULT_PRIMARY_HEX = '#713F4B';

/**
 * Normalizes a 3-digit or 6-digit hex color string to uppercase `#RRGGBB`.
 * Falls back to `fallback` when the input is invalid.
 */
export function normalizeHexColor(
  value: string | undefined | null,
  fallback: string = DEFAULT_PRIMARY_HEX
): string {
  if (!value) return fallback;
  const trimmed = value.trim();

  const fullMatch = HEX_FULL_RE.exec(trimmed);
  if (fullMatch) {
    return `#${fullMatch[1].toUpperCase()}`;
  }

  const shortMatch = HEX_SHORT_RE.exec(trimmed);
  if (shortMatch) {
    const [r, g, b] = shortMatch[1].split('');
    return `#${r}${r}${g}${g}${b}${b}`.toUpperCase();
  }

  return fallback;
}

function hexToRgb(hex: string): { r: number; g: number; b: number } {
  const normalized = normalizeHexColor(hex);
  const intVal = Number.parseInt(normalized.slice(1), 16);
  return {
    r: (intVal >> 16) & 255,
    g: (intVal >> 8) & 255,
    b: intVal & 255,
  };
}

function srgbChannelToLinear(channel: number): number {
  const s = channel / 255;
  return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
}

/**
 * Computes WCAG 2.1 relative luminance (0..1) for a hex color.
 */
export function getRelativeLuminance(hex: string): number {
  const { r, g, b } = hexToRgb(hex);
  return (
    0.2126 * srgbChannelToLinear(r) +
    0.7152 * srgbChannelToLinear(g) +
    0.0722 * srgbChannelToLinear(b)
  );
}

/**
 * Computes WCAG contrast ratio between two hex colors (1..21).
 */
export function getContrastRatio(hexA: string, hexB: string): number {
  const lumA = getRelativeLuminance(hexA);
  const lumB = getRelativeLuminance(hexB);
  const lighter = Math.max(lumA, lumB);
  const darker = Math.min(lumA, lumB);
  return (lighter + 0.05) / (darker + 0.05);
}

/**
 * Picks `#FFFFFF` or `#1C1917` depending on which yields higher WCAG contrast on `backgroundHex`.
 */
export function getReadableForeground(backgroundHex: string): '#FFFFFF' | '#1C1917' {
  const onWhite = getContrastRatio(backgroundHex, '#FFFFFF');
  const onInk = getContrastRatio(backgroundHex, '#1C1917');
  return onWhite >= onInk ? '#FFFFFF' : '#1C1917';
}

export interface TenantThemeCssOverrides {
  primaryHover?: string;
  primarySoft?: string;
  primaryBorder?: string;
  primaryForeground?: string;
}

/**
 * Generates scoped CSS custom properties for a tenant subtree using CSS `color-mix()`.
 * Keeps platform `:root` untouched so navigating away never leaks shop colors.
 */
export function buildTenantThemeStyle(
  primaryHex: string,
  overrides?: TenantThemeCssOverrides
): React.CSSProperties {
  const primary = normalizeHexColor(primaryHex);
  const foreground = overrides?.primaryForeground || getReadableForeground(primary);
  const hover = overrides?.primaryHover || `color-mix(in srgb, ${primary} 84%, black)`;
  const soft = overrides?.primarySoft || `color-mix(in srgb, ${primary} 11%, white)`;
  const border = overrides?.primaryBorder || `color-mix(in srgb, ${primary} 24%, white)`;

  return {
    '--dx-primary': primary,
    '--dx-primary-hover': hover,
    '--dx-primary-soft': soft,
    '--dx-primary-border': border,
    '--dx-primary-foreground': foreground,
    '--dx-ring': primary,
    '--color-primary': primary,
    '--color-primary-hover': hover,
    '--color-primary-soft': soft,
    '--color-primary-border': border,
    '--color-primary-foreground': foreground,
    '--color-ring': primary,
  } as React.CSSProperties;
}
