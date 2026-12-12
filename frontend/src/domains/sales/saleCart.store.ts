import type { SaleCartItem } from './sales.types';

export const SALE_CART_UPDATED_EVENT = 'dipxinh_sale_cart_updated';

function getStorageKey(shopSlug: string): string {
  return `dx_sale_cart_${shopSlug}`;
}

function emitCartUpdated(shopSlug: string) {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(SALE_CART_UPDATED_EVENT, { detail: { shopSlug } }));
  }
}

export const saleCartStore = {
  getItems: (shopSlug: string): SaleCartItem[] => {
    if (!shopSlug || typeof window === 'undefined') return [];
    try {
      const raw = window.localStorage.getItem(getStorageKey(shopSlug));
      if (!raw) return [];
      const parsed = JSON.parse(raw);
      return Array.isArray(parsed) ? parsed : [];
    } catch {
      return [];
    }
  },

  getCount: (shopSlug: string): number => {
    return saleCartStore.getItems(shopSlug).reduce((sum, item) => sum + Math.max(0, item.quantity), 0);
  },

  getSubtotal: (shopSlug: string): number => {
    return saleCartStore
      .getItems(shopSlug)
      .reduce((sum, item) => sum + item.unitSalePrice * item.quantity, 0);
  },

  addItem: (shopSlug: string, item: SaleCartItem): SaleCartItem[] => {
    const items = saleCartStore.getItems(shopSlug);
    const idx = items.findIndex((x) => x.variantId === item.variantId);
    if (idx >= 0) {
      items[idx] = {
        ...items[idx],
        ...item,
        quantity: items[idx].quantity + Math.max(1, item.quantity),
      };
    } else {
      items.push({ ...item, quantity: Math.max(1, item.quantity) });
    }
    try {
      window.localStorage.setItem(getStorageKey(shopSlug), JSON.stringify(items));
    } catch {
      // ignore storage quota errors
    }
    emitCartUpdated(shopSlug);
    return items;
  },

  updateQuantity: (shopSlug: string, variantId: string, quantity: number): SaleCartItem[] => {
    let items = saleCartStore.getItems(shopSlug);
    if (quantity <= 0) {
      items = items.filter((x) => x.variantId !== variantId);
    } else {
      items = items.map((x) => (x.variantId === variantId ? { ...x, quantity } : x));
    }
    try {
      window.localStorage.setItem(getStorageKey(shopSlug), JSON.stringify(items));
    } catch {
      // ignore
    }
    emitCartUpdated(shopSlug);
    return items;
  },

  removeItem: (shopSlug: string, variantId: string): SaleCartItem[] => {
    return saleCartStore.updateQuantity(shopSlug, variantId, 0);
  },

  clear: (shopSlug: string): void => {
    try {
      window.localStorage.removeItem(getStorageKey(shopSlug));
    } catch {
      // ignore
    }
    emitCartUpdated(shopSlug);
  },
};
