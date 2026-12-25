import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { apiClient } from './client';
import { tokenManager } from './token-manager';
import { ApiClientError } from './types';

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('apiClient', () => {
  const fetchMock = vi.fn<typeof fetch>();

  beforeEach(() => {
    tokenManager.clearAccessToken();
    fetchMock.mockReset();
    vi.stubGlobal('fetch', fetchMock);
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('attaches Bearer token and credentials: include', async () => {
    tokenManager.setAccessToken('old-token');
    fetchMock.mockResolvedValueOnce(jsonResponse({ ok: true }));

    const result = await apiClient.get<{ ok: boolean }>('/v1/me/shops');
    expect(result).toEqual({ ok: true });
    expect(fetchMock).toHaveBeenCalledTimes(1);

    const [url, init] = fetchMock.mock.calls[0];
    expect(url).toBe('/v1/me/shops');
    expect(init?.credentials).toBe('include');
    const headers = init?.headers as Record<string, string> | undefined;
    expect(headers?.['Authorization']).toBe('Bearer old-token');
  });

  it('deduplicates concurrent 401 token refreshes and replays all queued requests', async () => {
    tokenManager.setAccessToken('expired-token');
    let refreshCalls = 0;

    fetchMock.mockImplementation(async (input, init) => {
      const url = String(input);
      if (url === '/v1/auth/refresh') {
        refreshCalls += 1;
        await new Promise((r) => setTimeout(r, 15));
        return jsonResponse({ accessToken: 'fresh-token' });
      }
      const headers = init?.headers as Record<string, string> | undefined;
      const auth = headers?.['Authorization'];
      if (auth === 'Bearer fresh-token') {
        return jsonResponse({ endpoint: url, ok: true });
      }
      return jsonResponse({ detail: 'Token expired', code: 'UNAUTHORIZED' }, 401);
    });

    const [r1, r2, r3] = await Promise.all([
      apiClient.get('/v1/resource-a'),
      apiClient.get('/v1/resource-b'),
      apiClient.get('/v1/resource-c'),
    ]);

    expect(refreshCalls).toBe(1);
    expect(tokenManager.getAccessToken()).toBe('fresh-token');
    expect(r1).toEqual({ endpoint: '/v1/resource-a', ok: true });
    expect(r2).toEqual({ endpoint: '/v1/resource-b', ok: true });
    expect(r3).toEqual({ endpoint: '/v1/resource-c', ok: true });
  });

  it('clears token, emits dipxinh_unauthorized, and rejects queued requests when refresh fails', async () => {
    tokenManager.setAccessToken('expired-token');
    const unauthorizedListener = vi.fn();
    window.addEventListener('dipxinh_unauthorized', unauthorizedListener);

    fetchMock.mockImplementation(async (input) => {
      if (String(input) === '/v1/auth/refresh') {
        return jsonResponse({ detail: 'Refresh invalid' }, 401);
      }
      return jsonResponse({ detail: 'Unauthorized' }, 401);
    });

    const results = await Promise.allSettled([
      apiClient.get('/v1/a'),
      apiClient.get('/v1/b'),
    ]);

    window.removeEventListener('dipxinh_unauthorized', unauthorizedListener);
    expect(tokenManager.getAccessToken()).toBeNull();
    expect(unauthorizedListener).toHaveBeenCalledTimes(1);
    for (const res of results) {
      expect(res.status).toBe('rejected');
      if (res.status === 'rejected') {
        expect(res.reason).toBeInstanceOf(ApiClientError);
        expect((res.reason as ApiClientError).status).toBe(401);
      }
    }
  });

  it('parses RFC 7807 / ApiErrorResponse payload into ApiClientError', async () => {
    fetchMock.mockResolvedValueOnce(
      jsonResponse(
        {
          status: 400,
          code: 'VALIDATION_ERROR',
          detail: 'Dữ liệu không hợp lệ',
          fieldErrors: { phone: 'SĐT sai định dạng' },
        },
        400
      )
    );

    await expect(apiClient.post('/v1/public/test', {})).rejects.toMatchObject({
      name: 'ApiClientError',
      status: 400,
      error: 'VALIDATION_ERROR',
      message: 'Dữ liệu không hợp lệ',
      fieldErrors: { phone: 'SĐT sai định dạng' },
    });
  });
});
