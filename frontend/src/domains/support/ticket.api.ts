import { apiClient } from '@/shared/http';
import type {
  CreateSupportTicketInput,
  ShopAiInsightsDto,
  SupportTicketDetailDto,
  SupportTicketMessageDto,
  SupportTicketSummaryDto,
  TicketPriority,
  TicketStatus,
  UploadedSupportMediaDto,
} from './support.types';

function buildQuery(params: Record<string, string | undefined | null>): string {
  const qs = new URLSearchParams();
  for (const [key, val] of Object.entries(params)) {
    if (val !== undefined && val !== null && val !== '') {
      qs.set(key, val);
    }
  }
  const str = qs.toString();
  return str ? `?${str}` : '';
}

export const ticketApi = {
  // --- Shop endpoints ---
  listShopTickets: (shopId: string, status?: TicketStatus): Promise<SupportTicketSummaryDto[]> =>
    apiClient.get<SupportTicketSummaryDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/support-tickets${buildQuery({ status })}`
    ),

  createShopTicket: (
    shopId: string,
    input: CreateSupportTicketInput
  ): Promise<SupportTicketDetailDto> =>
    apiClient.post<SupportTicketDetailDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/support-tickets`,
      input
    ),

  getShopTicket: (shopId: string, ticketId: string): Promise<SupportTicketDetailDto> =>
    apiClient.get<SupportTicketDetailDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/support-tickets/${encodeURIComponent(ticketId)}`
    ),

  addShopMessage: (
    shopId: string,
    ticketId: string,
    body: string,
    attachments: string[] = []
  ): Promise<SupportTicketMessageDto> =>
    apiClient.post<SupportTicketMessageDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/support-tickets/${encodeURIComponent(ticketId)}/messages`,
      { body, attachments }
    ),

  uploadMedia: (shopId: string, file: File): Promise<UploadedSupportMediaDto> => {
    const formData = new FormData();
    formData.append('file', file);
    return apiClient.upload<UploadedSupportMediaDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/support-tickets/media`,
      formData
    );
  },

  generateShopInsights: (
    shopId: string,
    from: string,
    to: string
  ): Promise<ShopAiInsightsDto> =>
    apiClient.post<ShopAiInsightsDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/reports/ai-insights${buildQuery({ from, to })}`,
      {}
    ),

  // --- Platform Admin endpoints ---
  listPlatformTickets: (filter?: {
    status?: TicketStatus;
    priority?: TicketPriority;
    shopId?: string;
    q?: string;
  }): Promise<SupportTicketSummaryDto[]> =>
    apiClient.get<SupportTicketSummaryDto[]>(
      `/v1/platform/support-tickets${buildQuery({
        status: filter?.status,
        priority: filter?.priority,
        shopId: filter?.shopId,
        q: filter?.q,
      })}`
    ),

  getPlatformTicket: (ticketId: string): Promise<SupportTicketDetailDto> =>
    apiClient.get<SupportTicketDetailDto>(
      `/v1/platform/support-tickets/${encodeURIComponent(ticketId)}`
    ),

  addPlatformMessage: (
    ticketId: string,
    payload: { body: string; attachments?: string[]; isInternalNote: boolean }
  ): Promise<SupportTicketMessageDto> =>
    apiClient.post<SupportTicketMessageDto>(
      `/v1/platform/support-tickets/${encodeURIComponent(ticketId)}/messages`,
      payload
    ),

  updatePlatformStatus: (
    ticketId: string,
    payload: { status?: TicketStatus; priority?: TicketPriority }
  ): Promise<SupportTicketSummaryDto> =>
    apiClient.patch<SupportTicketSummaryDto>(
      `/v1/platform/support-tickets/${encodeURIComponent(ticketId)}/status`,
      payload
    ),

  retriagePlatformTicket: (ticketId: string): Promise<SupportTicketSummaryDto> =>
    apiClient.post<SupportTicketSummaryDto>(
      `/v1/platform/support-tickets/${encodeURIComponent(ticketId)}/retriage`,
      {}
    ),
};
