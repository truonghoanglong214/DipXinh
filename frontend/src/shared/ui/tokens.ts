/**
 * DịpXinh Design System Tokens — Modern Atelier Precision
 * Unified tokens shared across Dashboard, Storefront, Marketing, and Platform Admin.
 */

export interface StoreBrandTheme {
  id: string;
  name: string;
  description: string;
  primary: string;
  primaryHover: string;
  primarySoft: string;
  primaryBorder?: string;
  primaryForeground: string;
}

export const STORE_BRAND_PRESETS: StoreBrandTheme[] = [
  {
    id: 'dipxinh-atelier',
    name: 'DịpXinh Atelier (Mặc định)',
    description: 'Đỏ rượu vang trầm sang trọng, chuẩn nhận diện nền tảng DịpXinh.',
    primary: '#713F4B',
    primaryHover: '#5C303B',
    primarySoft: '#F3E8EA',
    primaryBorder: '#DEC6CB',
    primaryForeground: '#FFFFFF',
  },
  {
    id: 'imperial-emerald',
    name: 'Ngọc Lục Bảo (Imperial Emerald)',
    description: 'Thanh lịch hoàng gia, phù hợp áo dài & trang phục sự kiện.',
    primary: '#235347',
    primaryHover: '#1A3F36',
    primarySoft: '#E6F1EE',
    primaryBorder: '#BBD8D0',
    primaryForeground: '#FFFFFF',
  },
  {
    id: 'midnight-sapphire',
    name: 'Lam Đêm (Midnight Sapphire)',
    description: 'Hiện đại, sắc sảo, phù hợp âu phục & đầm tiệc tối.',
    primary: '#1E3A5F',
    primaryHover: '#142842',
    primarySoft: '#E6EEF7',
    primaryBorder: '#C0D4EA',
    primaryForeground: '#FFFFFF',
  },
  {
    id: 'terracotta-chic',
    name: 'Đất Nung (Terracotta Chic)',
    description: 'Ấm áp, tinh tế, gợi cảm hứng thủ công và lụa tự nhiên.',
    primary: '#A34836',
    primaryHover: '#863626',
    primarySoft: '#F8EAE6',
    primaryBorder: '#E7C5BC',
    primaryForeground: '#FFFFFF',
  },
  {
    id: 'noir-minimalist',
    name: 'Tối Giản Carbon (Noir Luxe)',
    description: 'Đen than trung tính, tối ưu cho cửa hàng thời trang tối giản.',
    primary: '#18181B',
    primaryHover: '#27272A',
    primarySoft: '#ECECEF',
    primaryBorder: '#D4D4D8',
    primaryForeground: '#FFFFFF',
  },
];

export const DESIGN_TOKENS = {
  colors: {
    canvas: '#FAF8F5',
    surface: '#FFFFFF',
    surfaceElevated: '#FFFFFF',
    surfaceSubtle: '#F5F2ED',
    surfaceHover: '#EFEAE2',
    border: '#E7E2DA',
    borderSubtle: '#F0ECE5',
    borderStrong: '#D5CDC2',

    ink: '#1C1917',
    inkMuted: '#57534E',
    inkSubtle: '#78716C',
    inkPlaceholder: '#A8A29E',

    brandWine: '#713F4B',
    brandWineDark: '#5C303B',
    brandGold: '#9A7B4F',
    brandGoldSoft: '#F6F0E4',

    status: {
      success: {
        text: '#166534',
        bg: '#ECFDF5',
        border: '#BBF7D0',
        solid: '#15803D',
      },
      warning: {
        text: '#92400E',
        bg: '#FFFBEB',
        border: '#FDE68A',
        solid: '#B45309',
      },
      danger: {
        text: '#991B1B',
        bg: '#FEF2F2',
        border: '#FECACA',
        solid: '#B91C1C',
      },
      info: {
        text: '#075985',
        bg: '#F0F9FF',
        border: '#BAE6FD',
        solid: '#0369A1',
      },
      neutral: {
        text: '#44403C',
        bg: '#F5F2ED',
        border: '#E7E2DA',
        solid: '#57534E',
      },
    },
  },

  typography: {
    fonts: {
      sans: '"Be Vietnam Pro", -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif',
      display: '"Playfair Display", Georgia, serif',
      mono: '"JetBrains Mono", ui-monospace, SFMono-Regular, Menlo, monospace',
    },
    sizes: {
      editorialHero: 'text-4xl md:text-5xl font-display font-medium tracking-tight leading-[1.12]',
      editorialSection: 'text-2xl md:text-3xl font-display font-semibold tracking-tight leading-[1.2]',
      pageTitle: 'text-xl md:text-2xl font-sans font-semibold tracking-tight leading-[1.25]',
      sectionTitle: 'text-base md:text-lg font-sans font-semibold leading-[1.35]',
      cardTitle: 'text-sm md:text-base font-sans font-semibold leading-[1.4]',
      body: 'text-sm font-sans leading-[1.55]',
      bodySm: 'text-xs font-sans leading-[1.5]',
      label: 'text-xs font-sans font-semibold leading-[1.35]',
      caption: 'text-[11px] font-sans font-medium text-ink-muted leading-[1.4]',
      monoCode: 'text-xs font-mono font-medium tabular-nums',
      kpiMetric: 'text-2xl font-sans font-semibold tracking-tight tabular-nums leading-[1.15]',
    },
  },

  spacing: {
    xs: '4px',
    sm: '8px',
    md: '12px',
    base: '16px',
    lg: '24px',
    xl: '32px',
    '2xl': '48px',
    '3xl': '64px',
  },

  radius: {
    sm: '0.25rem',
    md: '0.375rem',
    lg: '0.5rem',
    xl: '0.75rem',
    '2xl': '1rem',
    full: '9999px',
  },
} as const;
