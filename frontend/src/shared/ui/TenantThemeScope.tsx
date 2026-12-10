import React, { createContext, useContext, useEffect, useMemo, useState } from 'react';
import {
  buildTenantThemeStyle,
  cn,
  getReadableForeground,
  normalizeHexColor,
} from '@/shared/utils';
import { STORE_BRAND_PRESETS, type StoreBrandTheme } from './tokens';

export interface TenantThemeContextValue {
  activeTheme: StoreBrandTheme;
  setThemeById: (id: string) => void;
  setCustomTheme: (theme: Partial<StoreBrandTheme> & { primary: string }) => void;
  presets: StoreBrandTheme[];
}

const TenantThemeContext = createContext<TenantThemeContextValue | undefined>(undefined);

function createThemeFromAccent(
  accentColor: string,
  base?: Partial<StoreBrandTheme>
): StoreBrandTheme {
  const primary = normalizeHexColor(accentColor);
  const matchedPreset = STORE_BRAND_PRESETS.find(
    (preset) => preset.primary.toUpperCase() === primary
  );

  if (matchedPreset && !base?.name) {
    return matchedPreset;
  }

  return {
    id: base?.id || `tenant-${primary.slice(1).toLowerCase()}`,
    name: base?.name || 'Nhận diện Cửa hàng',
    description: base?.description || 'Tùy biến màu sắc riêng theo từng cửa hàng.',
    primary,
    primaryHover: base?.primaryHover || `color-mix(in srgb, ${primary} 84%, black)`,
    primarySoft: base?.primarySoft || `color-mix(in srgb, ${primary} 11%, white)`,
    primaryBorder: base?.primaryBorder || `color-mix(in srgb, ${primary} 24%, white)`,
    primaryForeground: base?.primaryForeground || getReadableForeground(primary),
  };
}

export interface TenantThemeScopeProps {
  /** Full theme preset or shop theme object. */
  theme?: StoreBrandTheme;
  /** Legacy alias kept for compatibility with existing ThemeProvider callers. */
  initialTheme?: StoreBrandTheme;
  /** Shorthand hex accent color (e.g. `shop.accentColor`) when a full theme object is not needed. */
  accentColor?: string;
  className?: string;
  children: React.ReactNode;
}

/**
 * Isolates a shop's brand accent CSS variables (`--dx-primary*`) strictly to its DOM subtree.
 * Never mutates `:root` (`document.documentElement`), preventing color leakage across
 * Storefront, Marketing, Dashboard, and Platform Admin routes.
 */
export const TenantThemeScope: React.FC<TenantThemeScopeProps> = ({
  theme,
  initialTheme,
  accentColor,
  className,
  children,
}) => {
  const resolvedPropTheme = useMemo<StoreBrandTheme>(() => {
    const incoming = theme ?? initialTheme;
    if (incoming) {
      const normalizedPrimary = normalizeHexColor(incoming.primary);
      return {
        ...incoming,
        primary: normalizedPrimary,
        primaryHover:
          incoming.primaryHover && incoming.primaryHover !== incoming.primary
            ? incoming.primaryHover
            : `color-mix(in srgb, ${normalizedPrimary} 84%, black)`,
        primarySoft:
          incoming.primarySoft || `color-mix(in srgb, ${normalizedPrimary} 11%, white)`,
        primaryBorder:
          incoming.primaryBorder || `color-mix(in srgb, ${normalizedPrimary} 24%, white)`,
        primaryForeground:
          incoming.primaryForeground || getReadableForeground(normalizedPrimary),
      };
    }
    if (accentColor) {
      return createThemeFromAccent(accentColor);
    }
    return STORE_BRAND_PRESETS[0];
  }, [
    theme?.id,
    theme?.name,
    theme?.description,
    theme?.primary,
    theme?.primaryHover,
    theme?.primarySoft,
    theme?.primaryBorder,
    theme?.primaryForeground,
    initialTheme?.id,
    initialTheme?.name,
    initialTheme?.description,
    initialTheme?.primary,
    initialTheme?.primaryHover,
    initialTheme?.primarySoft,
    initialTheme?.primaryBorder,
    initialTheme?.primaryForeground,
    accentColor,
  ]);

  const [activeTheme, setActiveTheme] = useState<StoreBrandTheme>(resolvedPropTheme);

  // Reactively sync when navigating between different `:slug` shops or when shop settings change.
  useEffect(() => {
    setActiveTheme(resolvedPropTheme);
  }, [resolvedPropTheme]);

  const setThemeById = (id: string) => {
    const found = STORE_BRAND_PRESETS.find((preset) => preset.id === id);
    if (found) {
      setActiveTheme(found);
    }
  };

  const setCustomTheme = (custom: Partial<StoreBrandTheme> & { primary: string }) => {
    setActiveTheme(createThemeFromAccent(custom.primary, custom));
  };

  const scopeStyle = useMemo(
    () =>
      buildTenantThemeStyle(activeTheme.primary, {
        primaryHover: activeTheme.primaryHover,
        primarySoft: activeTheme.primarySoft,
        primaryBorder: activeTheme.primaryBorder,
        primaryForeground: activeTheme.primaryForeground,
      }),
    [activeTheme]
  );

  const contextValue = useMemo<TenantThemeContextValue>(
    () => ({
      activeTheme,
      setThemeById,
      setCustomTheme,
      presets: STORE_BRAND_PRESETS,
    }),
    [activeTheme]
  );

  return (
    <TenantThemeContext.Provider value={contextValue}>
      <div
        data-tenant-theme={activeTheme.id}
        style={scopeStyle}
        className={cn(className ? className : 'contents')}
      >
        {children}
      </div>
    </TenantThemeContext.Provider>
  );
};

export function useTenantTheme(): TenantThemeContextValue {
  const context = useContext(TenantThemeContext);
  if (!context) {
    return {
      activeTheme: STORE_BRAND_PRESETS[0],
      setThemeById: () => {},
      setCustomTheme: () => {},
      presets: STORE_BRAND_PRESETS,
    };
  }
  return context;
}

/** Backward-compatible scoped aliases kept during rolling migration (RD-01 -> RD-16). */
export const ThemeProvider = TenantThemeScope;
export const useStoreTheme = useTenantTheme;
