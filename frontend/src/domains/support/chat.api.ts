import { apiClient, tokenManager } from '@/shared/http';
import type {
  ChatAiMode,
  ChatConversationDto,
  ChatConversationStatus,
  ChatMessageDto,
  StartConversationResponseDto,
  StylistCopilotDto,
  UploadedSupportMediaDto,
} from './support.types';

const rawEnvBase = (
  (import.meta.env.VITE_API_BASE_URL as string | undefined) ||
  (import.meta.env.VITE_API_URL as string | undefined) ||
  ''
).trim();
export const CHAT_API_BASE_URL = rawEnvBase === '/v1' ? '' : rawEnvBase.replace(/\/+$/, '');

function guestHeaders(visitorToken?: string | null): HeadersInit {
  const headers: Record<string, string> = {
    Accept: 'application/json',
    'Content-Type': 'application/json',
  };
  const accessToken = tokenManager.getAccessToken();
  if (accessToken) {
    headers.Authorization = `Bearer ${accessToken}`;
  }
  if (visitorToken) {
    headers['X-Visitor-Token'] = visitorToken;
  }
  return headers;
}

async function parseJsonOrThrow<T>(resp: Response): Promise<T> {
  if (!resp.ok) {
    let message = `HTTP ${resp.status}`;
    try {
      const data = await resp.json();
      if (data?.detail) message = data.detail;
      else if (data?.message) message = data.message;
    } catch {
      // ignore non-json error body
    }
    throw new Error(message);
  }
  return (await resp.json()) as T;
}

export const chatApi = {
  // --- Storefront (Guest via X-Visitor-Token OR logged-in Customer via JWT) ---
  startOrResumeConversation: async (
    slug: string,
    payload?: { guestName?: string; guestPhone?: string }
  ): Promise<StartConversationResponseDto> => {
    const resp = await fetch(
      `${CHAT_API_BASE_URL}/v1/storefront/shops/${encodeURIComponent(slug)}/chat/conversations`,
      {
        method: 'POST',
        headers: guestHeaders(),
        body: JSON.stringify(payload ?? {}),
      }
    );
    return parseJsonOrThrow<StartConversationResponseDto>(resp);
  },

  listStorefrontMessages: async (
    slug: string,
    conversationId: string,
    visitorToken?: string | null
  ): Promise<ChatMessageDto[]> => {
    const resp = await fetch(
      `${CHAT_API_BASE_URL}/v1/storefront/shops/${encodeURIComponent(slug)}/chat/conversations/${encodeURIComponent(conversationId)}/messages`,
      { method: 'GET', headers: guestHeaders(visitorToken) }
    );
    return parseJsonOrThrow<ChatMessageDto[]>(resp);
  },

  sendStorefrontMessage: async (
    slug: string,
    conversationId: string,
    payload: { body: string; attachments?: string[] },
    visitorToken?: string | null
  ): Promise<ChatMessageDto> => {
    const resp = await fetch(
      `${CHAT_API_BASE_URL}/v1/storefront/shops/${encodeURIComponent(slug)}/chat/conversations/${encodeURIComponent(conversationId)}/messages`,
      {
        method: 'POST',
        headers: guestHeaders(visitorToken),
        body: JSON.stringify({ body: payload.body, attachments: payload.attachments ?? [] }),
      }
    );
    return parseJsonOrThrow<ChatMessageDto>(resp);
  },

  updateGuestContact: async (
    slug: string,
    conversationId: string,
    payload: { guestName: string; guestPhone: string },
    visitorToken?: string | null
  ): Promise<ChatConversationDto> => {
    const resp = await fetch(
      `${CHAT_API_BASE_URL}/v1/storefront/shops/${encodeURIComponent(slug)}/chat/conversations/${encodeURIComponent(conversationId)}/contact`,
      {
        method: 'PATCH',
        headers: guestHeaders(visitorToken),
        body: JSON.stringify(payload),
      }
    );
    return parseJsonOrThrow<ChatConversationDto>(resp);
  },

  requestHandoff: async (
    slug: string,
    conversationId: string,
    visitorToken?: string | null
  ): Promise<ChatConversationDto> => {
    const resp = await fetch(
      `${CHAT_API_BASE_URL}/v1/storefront/shops/${encodeURIComponent(slug)}/chat/conversations/${encodeURIComponent(conversationId)}/handoff`,
      {
        method: 'POST',
        headers: guestHeaders(visitorToken),
      }
    );
    return parseJsonOrThrow<ChatConversationDto>(resp);
  },

  uploadStorefrontImage: async (slug: string, file: File): Promise<UploadedSupportMediaDto> => {
    const formData = new FormData();
    formData.append('file', file);
    const resp = await fetch(
      `${CHAT_API_BASE_URL}/v1/storefront/shops/${encodeURIComponent(slug)}/chat/media`,
      {
        method: 'POST',
        body: formData,
      }
    );
    return parseJsonOrThrow<UploadedSupportMediaDto>(resp);
  },

  // --- Shop Dashboard Inbox ---
  listShopConversations: (
    shopId: string,
    filter: 'ALL' | 'UNREAD' | 'HANDOFF' | 'AI_ACTIVE' = 'ALL'
  ): Promise<ChatConversationDto[]> =>
    apiClient.get<ChatConversationDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/chat/conversations?filter=${encodeURIComponent(filter)}`
    ),

  getUnreadCount: (shopId: string): Promise<{ unreadCount: number }> =>
    apiClient.get<{ unreadCount: number }>(
      `/v1/shops/${encodeURIComponent(shopId)}/chat/unread-count`
    ),

  listShopMessages: (shopId: string, conversationId: string): Promise<ChatMessageDto[]> =>
    apiClient.get<ChatMessageDto[]>(
      `/v1/shops/${encodeURIComponent(shopId)}/chat/conversations/${encodeURIComponent(conversationId)}/messages`
    ),

  sendShopReply: (
    shopId: string,
    conversationId: string,
    payload: { body: string; attachments?: string[] }
  ): Promise<ChatMessageDto> =>
    apiClient.post<ChatMessageDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/chat/conversations/${encodeURIComponent(conversationId)}/messages`,
      payload
    ),

  updateAiMode: (
    shopId: string,
    conversationId: string,
    aiMode: ChatAiMode
  ): Promise<ChatConversationDto> =>
    apiClient.patch<ChatConversationDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/chat/conversations/${encodeURIComponent(conversationId)}/ai-mode`,
      { aiMode }
    ),

  updateConversationStatus: (
    shopId: string,
    conversationId: string,
    status: ChatConversationStatus
  ): Promise<ChatConversationDto> =>
    apiClient.patch<ChatConversationDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/chat/conversations/${encodeURIComponent(conversationId)}/status`,
      { status }
    ),

  generateCopilotDraft: (shopId: string, conversationId: string): Promise<StylistCopilotDto> =>
    apiClient.post<StylistCopilotDto>(
      `/v1/shops/${encodeURIComponent(shopId)}/chat/conversations/${encodeURIComponent(conversationId)}/copilot`,
      {}
    ),
};
