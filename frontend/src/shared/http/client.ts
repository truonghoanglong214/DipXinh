import { ApiClientError, type ApiErrorResponse, type RequestOptions } from './types';
import { tokenManager } from './token-manager';

const rawEnvBase = (
  (import.meta.env.VITE_API_BASE_URL as string | undefined) ||
  (import.meta.env.VITE_API_URL as string | undefined) ||
  ''
).trim();
const BASE_URL = rawEnvBase === '/v1' ? '' : rawEnvBase.replace(/\/+$/, '');

let isRefreshing = false;
let failedQueue: Array<{
  resolve: (value: unknown) => void;
  reject: (reason?: unknown) => void;
  config: { endpoint: string; options: RequestOptions };
}> = [];

const processQueue = (error: unknown, token: string | null = null) => {
  const queue = failedQueue;
  failedQueue = [];
  queue.forEach((promise) => {
    if (error || !token) {
      promise.reject(error);
    } else {
      promise.resolve(
        rawRequest(promise.config.endpoint, { ...promise.config.options, _retried: true })
      );
    }
  });
};

async function refreshAccessToken(): Promise<string> {
  try {
    const res = await fetch(`${BASE_URL}/v1/auth/refresh`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      credentials: 'include',
    });

    if (!res.ok) {
      throw new Error('Refresh token expired or invalid');
    }

    const data = (await res.json()) as { accessToken: string };
    tokenManager.setAccessToken(data.accessToken);
    return data.accessToken;
  } catch (err) {
    tokenManager.clearAccessToken();
    window.dispatchEvent(new CustomEvent('dipxinh_unauthorized'));
    throw err;
  }
}

async function rawRequest<T>(endpoint: string, options: RequestOptions = {}): Promise<T> {
  const { body, params, skipAuth = false, _retried = false, headers = {}, ...rest } = options;

  let url = `${BASE_URL}${endpoint}`;
  if (params) {
    const searchParams = new URLSearchParams();
    Object.entries(params).forEach(([key, value]) => {
      if (value !== undefined && value !== null) {
        searchParams.append(key, String(value));
      }
    });
    const queryString = searchParams.toString();
    if (queryString) {
      url += (url.includes('?') ? '&' : '?') + queryString;
    }
  }

  const isFormData = typeof FormData !== 'undefined' && body instanceof FormData;
  const requestHeaders: Record<string, string> = {
    ...(!isFormData ? { 'Content-Type': 'application/json' } : {}),
    ...(headers as Record<string, string>),
  };

  const currentToken = tokenManager.getAccessToken();
  if (!skipAuth && currentToken) {
    requestHeaders['Authorization'] = `Bearer ${currentToken}`;
  }

  let response: Response;
  try {
    response = await fetch(url, {
      ...rest,
      headers: requestHeaders,
      credentials: 'include',
      body:
        body === undefined
          ? undefined
          : isFormData
            ? (body as FormData)
            : JSON.stringify(body),
    });
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') {
      throw err;
    }
    throw new ApiClientError({
      message: 'Không thể kết nối đến máy chủ. Vui lòng kiểm tra kết nối mạng.',
      isNetworkError: true,
    });
  }

  const shouldAttemptRefresh =
    response.status === 401 &&
    !skipAuth &&
    !_retried &&
    !endpoint.includes('/auth/login') &&
    !endpoint.includes('/auth/refresh');

  if (shouldAttemptRefresh) {
    if (isRefreshing) {
      return new Promise<T>((resolve, reject) => {
        failedQueue.push({
          resolve: resolve as (value: unknown) => void,
          reject,
          config: { endpoint, options },
        });
      });
    }

    isRefreshing = true;
    try {
      const newToken = await refreshAccessToken();
      isRefreshing = false;
      processQueue(null, newToken);
      return rawRequest<T>(endpoint, { ...options, _retried: true });
    } catch {
      isRefreshing = false;
      const sessionExpiredError = new ApiClientError({
        message: 'Phiên làm việc đã hết hạn. Vui lòng đăng nhập lại.',
        status: 401,
      });
      processQueue(sessionExpiredError, null);
      throw sessionExpiredError;
    }
  }

  if (!response.ok) {
    let errorData: ApiErrorResponse | null = null;
    try {
      const rawErrText = await response.text();
      if (rawErrText) {
        errorData = JSON.parse(rawErrText) as ApiErrorResponse;
      }
    } catch {
      // Phản hồi không phải JSON
    }

    throw new ApiClientError({
      message:
        errorData?.detail ||
        errorData?.message ||
        `Yêu cầu thất bại với mã lỗi HTTP ${response.status}`,
      status: response.status,
      error: errorData?.code || errorData?.title || errorData?.error,
      path: errorData?.instance || errorData?.path,
      fieldErrors: errorData?.fieldErrors,
    });
  }

  if (response.status === 204 || response.status === 205) {
    return {} as T;
  }

  const text = await response.text();
  if (!text || !text.trim()) {
    return {} as T;
  }

  return JSON.parse(text) as T;
}

export const apiClient = {
  get: <T>(endpoint: string, options?: Omit<RequestOptions, 'body'>) =>
    rawRequest<T>(endpoint, { ...options, method: 'GET' }),

  post: <T>(endpoint: string, body?: unknown, options?: Omit<RequestOptions, 'body'>) =>
    rawRequest<T>(endpoint, { ...options, method: 'POST', body }),

  put: <T>(endpoint: string, body?: unknown, options?: Omit<RequestOptions, 'body'>) =>
    rawRequest<T>(endpoint, { ...options, method: 'PUT', body }),

  patch: <T>(endpoint: string, body?: unknown, options?: Omit<RequestOptions, 'body'>) =>
    rawRequest<T>(endpoint, { ...options, method: 'PATCH', body }),

  delete: <T>(endpoint: string, options?: Omit<RequestOptions, 'body'>) =>
    rawRequest<T>(endpoint, { ...options, method: 'DELETE' }),

  upload: <T>(endpoint: string, formData: FormData, options?: Omit<RequestOptions, 'body'>) =>
    rawRequest<T>(endpoint, { ...options, method: 'POST', body: formData }),
};
