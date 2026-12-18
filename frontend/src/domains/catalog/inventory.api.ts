import { apiClient } from '@/shared/http';
import type {
  InventoryMovementDto,
  InventoryRowDto,
  RentalStockDto,
  RentalUnitCondition,
  RentalUnitDto,
  RentalUnitScheduleResponseDto,
  SaleStockDto,
} from './catalog.types';

export const inventoryApi = {
  getInventorySnapshot: async (shopId: string): Promise<InventoryRowDto[]> => {
    return apiClient.get<InventoryRowDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/inventory`
    );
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
    payload: { quantityDelta: number; reason: string }
  ): Promise<SaleStockDto> => {
    return apiClient.post<SaleStockDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/variants/${encodeURIComponent(variantId)}/sale-stock/adjust`,
      { quantityDelta: payload.quantityDelta, reason: payload.reason }
    );
  },

  listMovements: async (shopId: string): Promise<InventoryMovementDto[]> => {
    return apiClient.get<InventoryMovementDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/inventory/movements`
    );
  },

  listRentalUnits: async (
    shopId: string,
    params?: { variantId?: string; condition?: RentalUnitCondition }
  ): Promise<RentalUnitDto[]> => {
    const query = new URLSearchParams();
    if (params?.variantId) query.set('variantId', params.variantId);
    if (params?.condition) query.set('condition', params.condition);
    const qs = query.toString();
    return apiClient.get<RentalUnitDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-units${qs ? `?${qs}` : ''}`
    );
  },

  createRentalUnits: async (
    shopId: string,
    payload: {
      variantId: string;
      count: number;
      unitCodePrefix?: string;
      initialCondition?: RentalUnitCondition;
    }
  ): Promise<RentalUnitDto[]> => {
    return apiClient.post<RentalUnitDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-units`,
      payload
    );
  },

  updateRentalUnitCondition: async (
    shopId: string,
    unitId: string,
    payload: { physicalCondition: RentalUnitCondition; actualReadyAt?: string | null }
  ): Promise<RentalUnitDto> => {
    return apiClient.patch<RentalUnitDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-units/${encodeURIComponent(unitId)}/condition`,
      payload
    );
  },

  markRentalUnitReady: async (shopId: string, unitId: string): Promise<RentalUnitDto> => {
    return apiClient.post<RentalUnitDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-units/${encodeURIComponent(unitId)}/mark-ready`,
      {}
    );
  },

  retireRentalUnit: async (shopId: string, unitId: string): Promise<void> => {
    await apiClient.delete(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-units/${encodeURIComponent(unitId)}`
    );
  },

  getRentalUnitSchedule: async (
    shopId: string,
    params?: { from?: string; to?: string; variantId?: string }
  ): Promise<RentalUnitScheduleResponseDto> => {
    const query = new URLSearchParams();
    if (params?.from) query.set('from', params.from);
    if (params?.to) query.set('to', params.to);
    if (params?.variantId) query.set('variantId', params.variantId);
    const qs = query.toString();
    return apiClient.get<RentalUnitScheduleResponseDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/rental-units/schedule${qs ? `?${qs}` : ''}`
    );
  },
};
