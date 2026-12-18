import { apiClient } from '@/shared/http';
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

export const authApi = {
  login: async (payload: LoginRequestDto): Promise<LoginResponseDto> => {
    return apiClient.post<LoginResponseDto>('/v1/auth/login', payload, { skipAuth: true });
  },

  register: async (payload: RegisterRequestDto): Promise<void> => {
    await apiClient.post('/v1/auth/register', payload, { skipAuth: true });
  },

  verifyEmail: async (token: string): Promise<void> => {
    await apiClient.post('/v1/auth/verify-email', { token }, { skipAuth: true });
  },

  resendVerification: async (email: string): Promise<void> => {
    await apiClient.post('/v1/auth/resend-verification', { email }, { skipAuth: true });
  },

  refresh: async (): Promise<LoginResponseDto> => {
    return apiClient.post<LoginResponseDto>('/v1/auth/refresh', {}, { skipAuth: true });
  },

  logout: async (): Promise<void> => {
    await apiClient.post('/v1/auth/logout', {}).catch(() => {});
  },

  requestPasswordReset: async (email: string): Promise<void> => {
    await apiClient.post('/v1/auth/forgot-password', { email }, { skipAuth: true });
  },

  resetPassword: async (token: string, newPassword: string): Promise<void> => {
    await apiClient.post('/v1/auth/reset-password', { token, newPassword }, { skipAuth: true });
  },

  listMySessions: async (): Promise<AuthSessionItem[]> => {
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
  },

  revokeSession: async (sessionId: string): Promise<void> => {
    await apiClient.delete(`/v1/auth/sessions/${encodeURIComponent(sessionId)}`);
  },

  logoutAllSessions: async (): Promise<void> => {
    await apiClient.post('/v1/auth/logout-all', {});
  },

  changePassword: async (payload: ChangePasswordRequestDto): Promise<void> => {
    await apiClient.post('/v1/auth/change-password', payload);
  },
};
