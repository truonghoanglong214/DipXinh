import { demoStore } from '@/devtools/demo-store';
import { apiClient, ApiClientError } from '@/shared/http';
import type {
  InventoryMovementDto,
  InventoryRowDto,
  RentalStockDto,
  SaleStockDto,
} from './catalog.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

function isFallbackEligible(err: unknown): boolean {
  return (
    DEMO_FALLBACK_ENABLED &&
    err instanceof ApiClientError &&
    (err.isNetworkError || err.status === 404 || err.status === 401 || err.status === 400)
  );
}

export const inventoryApi = {
  getInventorySnapshot: async (shopId: string): Promise<InventoryRowDto[]> => {
    try {
      return await apiClient.get<InventoryRowDto[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/inventory`
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        const state = demoStore.getState();
        return state.products
          .filter((p) => p.shopId === shopId)
          .flatMap((p, idx) =>
            (p.variants || []).map((v) => {
              const rentalUnitsCount = state.rentalUnits.filter(
                (u) => u.productId === p.id && u.variantId === v.id
              ).length;
              const usable = Math.max(1, rentalUnitsCount);
              return {
                productId: p.id,
                productSku: `DEMO-${idx + 1}`,
                productTitle: p.title,
                supportsRental: p.rentalPrice > 0,
                supportsSale: Boolean(p.salePrice && p.salePrice > 0),
                variantId: v.id,
                variantSku: `${p.id}-${v.size}-${v.color}`.toUpperCase(),
                sizeLabel: v.size,
                colorLabel: v.color,
                rentalBasePrice: p.rentalPrice,
                rentalBaseDays: 1,
                rentalExtraDayPrice: Math.round(p.rentalPrice * 0.35),
                securityDepositAmount: p.depositPrice,
                salePrice: p.salePrice ?? null,
                rentalStock: {
                  shopId,
                  variantId: v.id,
                  quantityTotal: usable,
                  quantityMaintenance: 0,
                  usableQuantity: usable,
                },
                saleStock: {
                  shopId,
                  variantId: v.id,
                  quantityOnHand: v.saleStock || 0,
                  quantityReserved: 0,
                  availableQuantity: v.saleStock || 0,
                },
              };
            })
          );
      }
      throw err;
    }
  },

  adjustRentalStock: async (
    shopId: string,
    variantId: string,
    payload: { totalDelta: number; maintenanceDelta: number; reason: string }
  ): Promise<RentalStockDto> => {
    return apiClient.post<RentalStockDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/variants/${encodeURIComponent(variantId)}/rental-stock/adjust`,
      payload
    );
  },

  adjustSaleStock: async (
    shopId: string,
    variantId: string,
    payload: { quantityDelta: number; reason: string; idempotencyKey?: string }
  ): Promise<SaleStockDto> => {
    return apiClient.post<SaleStockDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/variants/${encodeURIComponent(variantId)}/sale-stock/adjust`,
      { quantityDelta: payload.quantityDelta, reason: payload.reason },
      {
        headers: payload.idempotencyKey
          ? { 'Idempotency-Key': payload.idempotencyKey }
          : undefined,
      }
    );
  },

  listMovements: async (shopId: string): Promise<InventoryMovementDto[]> => {
    try {
      return await apiClient.get<InventoryMovementDto[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/inventory/movements`
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return [];
      }
      throw err;
    }
  },
};
