// Single-source HTTP client boundary (preserves uncommitted shared/api/client.ts & types.ts)
export { apiClient } from '@/shared/api/client';
export { tokenManager } from '@/shared/api/token-manager';
export {
  ApiClientError,
  type ApiErrorResponse,
  type RequestOptions,
} from '@/shared/api/types';
