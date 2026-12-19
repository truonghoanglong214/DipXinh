export const RENTAL_CART_UPDATED_EVENT = 'dipxinh_rental_cart_updated';

export interface RentalCartItem {
  variantId: string;
  productId: string;
  productTitle: string;
  variantLabel: string;
  imageUrl?: string;
  quantity: number;
  pickupAt: string;
  returnDueAt: string;
  rentalDays: number;
  unitRentalAmount: number;
  depositPerUnit: number;
}

export interface RentalCartState {
  pickupAt: string;
  returnDueAt: string;
  items: RentalCartItem[];
}

function getStorageKey(shopSlug: string): string {
  return `dx_rental_cart_${shopSlug}`;
}

function emitCartUpdated(shopSlug: string) {
  if (typeof window !== 'undefined') {
    window.dispatchEvent(new CustomEvent(RENTAL_CART_UPDATED_EVENT, { detail: { shopSlug } }));
  }
}

function readState(shopSlug: string): RentalCartState | null {
  if (!shopSlug || typeof window === 'undefined') return null;
  try {
    const raw = window.localStorage.getItem(getStorageKey(shopSlug));
    if (!raw) return null;
    const parsed = JSON.parse(raw) as RentalCartState;
    if (!parsed || !Array.isArray(parsed.items) || parsed.items.length === 0) {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

function writeState(shopSlug: string, state: RentalCartState | null) {
  if (typeof window === 'undefined') return;
  try {
    if (!state || state.items.length === 0) {
      window.localStorage.removeItem(getStorageKey(shopSlug));
    } else {
      window.localStorage.setItem(getStorageKey(shopSlug), JSON.stringify(state));
    }
  } catch {
    // ignore storage quota errors
  }
  emitCartUpdated(shopSlug);
}

export const rentalCartStore = {
  getState: (shopSlug: string): RentalCartState | null => readState(shopSlug),

  getItems: (shopSlug: string): RentalCartItem[] => readState(shopSlug)?.items ?? [],

  getCount: (shopSlug: string): number => {
    return (readState(shopSlug)?.items ?? []).reduce((sum, i) => sum + Math.max(0, i.quantity), 0);
  },

  addItem: (
    shopSlug: string,
    item: RentalCartItem,
    options?: { replaceOnDateMismatch?: boolean }
  ): { added: boolean; dateMismatch?: boolean; state: RentalCartState } => {
    const current = readState(shopSlug);
    const sameWindow =
      current != null &&
      current.pickupAt === item.pickupAt &&
      current.returnDueAt === item.returnDueAt;

    if (current && !sameWindow && !options?.replaceOnDateMismatch) {
      return { added: false, dateMismatch: true, state: current };
    }

    const baseItems = sameWindow && current ? [...current.items] : [];
    const idx = baseItems.findIndex((x) => x.variantId === item.variantId);
    if (idx >= 0) {
      baseItems[idx] = {
        ...baseItems[idx],
        ...item,
        quantity: baseItems[idx].quantity + Math.max(1, item.quantity),
      };
    } else {
      baseItems.push({ ...item, quantity: Math.max(1, item.quantity) });
    }

    const next: RentalCartState = {
      pickupAt: item.pickupAt,
      returnDueAt: item.returnDueAt,
      items: baseItems,
    };
    writeState(shopSlug, next);
    return { added: true, state: next };
  },

  updateQuantity: (shopSlug: string, variantId: string, quantity: number): RentalCartState | null => {
    const current = readState(shopSlug);
    if (!current) return null;
    const nextItems =
      quantity <= 0
        ? current.items.filter((x) => x.variantId !== variantId)
        : current.items.map((x) => (x.variantId === variantId ? { ...x, quantity } : x));

    if (nextItems.length === 0) {
      writeState(shopSlug, null);
      return null;
    }
    const next: RentalCartState = { ...current, items: nextItems };
    writeState(shopSlug, next);
    return next;
  },

  removeItem: (shopSlug: string, variantId: string): RentalCartState | null => {
    return rentalCartStore.updateQuantity(shopSlug, variantId, 0);
  },

  clear: (shopSlug: string): void => {
    writeState(shopSlug, null);
  },
};
