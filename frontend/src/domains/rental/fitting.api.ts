import { demoStore } from '@/devtools/demo-store';
import { apiClient, ApiClientError } from '@/shared/http';
import type {
  BookFittingPayload,
  FittingAppointmentDto,
  FittingPolicyDto,
  FittingSlotsDayDto,
  FittingStatus,
} from './rental.types';

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

function isFallbackEligible(err: unknown): boolean {
  return (
    DEMO_FALLBACK_ENABLED &&
    err instanceof ApiClientError &&
    (err.isNetworkError || err.status === 404 || err.status === 401 || err.status === 400)
  );
}

function buildDemoSlots(date: string): FittingSlotsDayDto {
  const slots: FittingSlotsDayDto['slots'] = [];
  const nowMs = Date.now();
  for (let h = 9; h < 21; h++) {
    for (const m of [0, 30]) {
      const pad = (n: number) => String(n).padStart(2, '0');
      const startIso = `${date}T${pad(h)}:${pad(m)}:00+07:00`;
      const startMs = new Date(startIso).getTime();
      const endMs = startMs + 30 * 60 * 1000;
      const endDate = new Date(endMs);
      const endH = pad(endDate.getHours());
      const endM = pad(endDate.getMinutes());
      const isPast = startMs <= nowMs;
      slots.push({
        startsAt: new Date(startMs).toISOString(),
        endsAt: new Date(endMs).toISOString(),
        label: `${pad(h)}:${pad(m)} – ${endH}:${endM}`,
        capacity: 2,
        bookedCount: 0,
        remainingSeats: 2,
        isPast,
        isAvailable: !isPast,
      });
    }
  }
  return {
    date,
    slotMinutes: 30,
    capacity: 2,
    timeZone: 'Asia/Ho_Chi_Minh',
    slots,
  };
}

export const fittingApi = {
  getStorefrontSlots: async (slug: string, date: string): Promise<FittingSlotsDayDto> => {
    try {
      return await apiClient.get<FittingSlotsDayDto>(
        `/v1/storefront/shops/${encodeURIComponent(slug)}/fitting-slots`,
        { skipAuth: true, params: { date } }
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return buildDemoSlots(date);
      }
      throw err;
    }
  },

  bookStorefrontFitting: async (
    slug: string,
    payload: BookFittingPayload
  ): Promise<FittingAppointmentDto> => {
    return apiClient.post<FittingAppointmentDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/fitting-appointments`,
      payload,
      { skipAuth: true }
    );
  },

  listShopFittings: async (shopId: string, date?: string): Promise<FittingAppointmentDto[]> => {
    try {
      return await apiClient.get<FittingAppointmentDto[]>(
        `/v1/shops/${encodeURIComponent(shopId)}/fitting-appointments`,
        { params: { date: date || undefined } }
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return demoStore
          .getState()
          .fittings.filter((f) => f.shopId === shopId)
          .map((f) => ({
            id: f.id,
            shopId: f.shopId,
            shopName: demoStore.getCurrentShop().name,
            startsAt: `${f.date}T09:00:00+07:00`,
            endsAt: `${f.date}T09:30:00+07:00`,
            status: f.status === 'SCHEDULED' ? 'CONFIRMED' : f.status,
            notes: f.notes || null,
            customer: {
              id: `fcust-${f.id}`,
              contactName: f.customerName,
              contactPhone: f.customerPhone,
            },
            items: f.desiredProductTitle
              ? [
                  {
                    variantId: `var-${f.id}`,
                    productTitle: f.desiredProductTitle,
                  },
                ]
              : [],
          }));
      }
      throw err;
    }
  },

  updateFittingStatus: async (
    shopId: string,
    appointmentId: string,
    status: FittingStatus
  ): Promise<FittingAppointmentDto> => {
    return apiClient.patch<FittingAppointmentDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/fitting-appointments/${encodeURIComponent(appointmentId)}/status`,
      { status }
    );
  },

  getFittingPolicy: async (shopId: string): Promise<FittingPolicyDto> => {
    try {
      return await apiClient.get<FittingPolicyDto>(
        `/v1/shops/${encodeURIComponent(shopId)}/fitting-policy`
      );
    } catch (err) {
      if (isFallbackEligible(err)) {
        return { slotMinutes: 30, capacity: 2, bufferMinutes: 0 };
      }
      throw err;
    }
  },

  updateFittingPolicy: async (
    shopId: string,
    payload: FittingPolicyDto
  ): Promise<FittingPolicyDto> => {
    return apiClient.put<FittingPolicyDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/fitting-policy`,
      payload
    );
  },
};
