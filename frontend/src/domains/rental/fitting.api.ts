import { apiClient } from '@/shared/http';
import type {
  BookFittingPayload,
  FittingAppointmentDto,
  FittingPolicyDto,
  FittingSlotsDayDto,
  FittingStatus,
} from './rental.types';

export const fittingApi = {
  getStorefrontSlots: async (slug: string, date: string, signal?: AbortSignal): Promise<FittingSlotsDayDto> => {
    return apiClient.get<FittingSlotsDayDto>(
      `/v1/storefront/shops/${encodeURIComponent(slug)}/fitting-slots`,
      { skipAuth: true, signal, params: { date } }
    );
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

  listShopFittings: async (shopId: string, date?: string, customerId?: string): Promise<FittingAppointmentDto[]> => {
    return apiClient.get<FittingAppointmentDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/fitting-appointments`,
      { params: { date: date || undefined, customerId: customerId || undefined } }
    );
  },

  createShopFitting: async (
    shopId: string,
    payload: BookFittingPayload
  ): Promise<FittingAppointmentDto> => {
    return apiClient.post<FittingAppointmentDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/fitting-appointments`,
      payload
    );
  },

  rescheduleFitting: async (
    shopId: string,
    appointmentId: string,
    startsAt: string
  ): Promise<FittingAppointmentDto> => {
    return apiClient.patch<FittingAppointmentDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/fitting-appointments/${encodeURIComponent(appointmentId)}/reschedule`,
      { startsAt }
    );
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
    return apiClient.get<FittingPolicyDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/fitting-policy`
    );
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
