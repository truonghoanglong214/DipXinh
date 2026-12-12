import { apiClient, ApiClientError } from '@/shared/http';
import type {
  AuthSessionItem,
  ChangePasswordRequestDto,
  LoginRequestDto,
  LoginResponseDto,
  RegisterRequestDto,
} from './auth.types';

interface BackendSessionItem {
  id: string;
  clientLabel?: string;
  deviceLabel?: string;
  ipAddress?: string;
  userAgent?: string;
  createdAt: string;
  lastUsedAt: string;
  absoluteExpiresAt?: string;
  expiresAt?: string;
  isCurrent: boolean;
}

const DEMO_FALLBACK_ENABLED = import.meta.env.VITE_ENABLE_DEMO_FALLBACK !== 'false';

const MOCK_SESSIONS: AuthSessionItem[] = [
  {
    id: 'sess-current',
    deviceLabel: 'Chrome trên Desktop (Phiên hiện tại)',
    ipAddress: '113.161.72.14',
    userAgent: 'Mozilla/5.0 Chrome/131',
    createdAt: new Date(Date.now() - 2 * 60 * 60 * 1000).toISOString(),
    lastUsedAt: new Date(Date.now() - 2 * 60 * 1000).toISOString(),
    expiresAt: new Date(Date.now() + 7 * 24 * 60 * 60 * 1000).toISOString(),
    isCurrent: true,
  },
  {
    id: 'sess-mobile-pos',
    deviceLabel: 'Safari trên iPhone 15 (Quầy lễ tân)',
    ipAddress: '113.161.72.19',
    userAgent: 'Mozilla/5.0 Mobile Safari',
    createdAt: new Date(Date.now() - 28 * 60 * 60 * 1000).toISOString(),
    lastUsedAt: new Date(Date.now() - 45 * 60 * 1000).toISOString(),
    expiresAt: new Date(Date.now() + 6 * 24 * 60 * 60 * 1000).toISOString(),
    isCurrent: false,
  },
];

let localFallbackSessions: AuthSessionItem[] = [...MOCK_SESSIONS];

export const authApi = {
  login: async (payload: LoginRequestDto): Promise<LoginResponseDto> => {
    return apiClient.post<LoginResponseDto>('/v1/auth/login', payload, { skipAuth: true });
  },

  register: async (payload: RegisterRequestDto): Promise<void> => {
    await apiClient.post('/v1/auth/register', payload, { skipAuth: true });
  },

  refresh: async (): Promise<LoginResponseDto> => {
    return apiClient.post<LoginResponseDto>('/v1/auth/refresh', {}, { skipAuth: true });
  },

  logout: async (): Promise<void> => {
    await apiClient.post('/v1/auth/logout', {}).catch(() => {});
  },

  requestPasswordReset: async (email: string): Promise<void> => {
    try {
      await apiClient.post('/v1/auth/forgot-password', { email }, { skipAuth: true });
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404)) {
        return;
      }
      throw err;
    }
  },

  listMySessions: async (): Promise<AuthSessionItem[]> => {
    try {
      const rows = await apiClient.get<BackendSessionItem[]>('/v1/auth/sessions');
      return rows.map((s) => ({
        id: s.id,
        deviceLabel: s.clientLabel || s.deviceLabel || 'Thiết bị đăng nhập',
        ipAddress: s.ipAddress,
        userAgent: s.userAgent,
        createdAt: s.createdAt,
        lastUsedAt: s.lastUsedAt,
        expiresAt: s.absoluteExpiresAt || s.expiresAt || s.createdAt,
        isCurrent: Boolean(s.isCurrent),
      }));
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        return [...localFallbackSessions];
      }
      throw err;
    }
  },

  revokeSession: async (sessionId: string): Promise<void> => {
    try {
      await apiClient.delete(`/v1/auth/sessions/${encodeURIComponent(sessionId)}`);
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        localFallbackSessions = localFallbackSessions.filter((s) => s.id !== sessionId);
        return;
      }
      throw err;
    }
  },

  revokeOtherSessions: async (): Promise<void> => {
    try {
      await apiClient.post('/v1/auth/logout-all', {});
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404 || err.status === 401)) {
        localFallbackSessions = localFallbackSessions.filter((s) => s.isCurrent);
        return;
      }
      throw err;
    }
  },

  changePassword: async (payload: ChangePasswordRequestDto): Promise<void> => {
    try {
      await apiClient.post('/v1/auth/change-password', payload);
    } catch (err) {
      if (DEMO_FALLBACK_ENABLED && err instanceof ApiClientError && (err.isNetworkError || err.status === 404)) {
        return;
      }
      throw err;
    }
  },
};
