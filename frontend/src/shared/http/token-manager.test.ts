import { describe, expect, it, vi } from 'vitest';
import { tokenManager } from './token-manager';

describe('tokenManager', () => {
  it('stores, updates, and clears in-memory access token', () => {
    tokenManager.clearAccessToken();
    expect(tokenManager.getAccessToken()).toBeNull();

    tokenManager.setAccessToken('jwt-abc');
    expect(tokenManager.getAccessToken()).toBe('jwt-abc');

    tokenManager.clearAccessToken();
    expect(tokenManager.getAccessToken()).toBeNull();
  });

  it('notifies subscribers and cleans up on unsubscribe', () => {
    const listener = vi.fn();
    const unsubscribe = tokenManager.subscribe(listener);

    tokenManager.setAccessToken('token-1');
    expect(listener).toHaveBeenCalledWith('token-1');

    unsubscribe();
    tokenManager.setAccessToken('token-2');
    expect(listener).toHaveBeenCalledTimes(1);

    tokenManager.clearAccessToken();
  });
});
