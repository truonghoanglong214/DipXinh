import { useEffect, useRef } from 'react';
import { tokenManager } from '@/shared/http';

export interface UseChatStreamOptions {
  /** Absolute or relative SSE endpoint URL (null disables streaming). */
  url: string | null;
  /** Use fetch ReadableStream with Authorization Bearer header (never leaks JWT in URL). */
  useAuthHeader?: boolean;
  /** Called whenever a named SSE event arrives. */
  onEvent: (eventName: string, data: unknown) => void;
  /** Called periodically (every 4s) if SSE disconnects so UI degrades gracefully to polling. */
  onPollFallback?: () => void;
}

/**
 * Lightweight SSE subscriber supporting EventSource (guest visitorToken) and authenticated
 * fetch streaming (shop staff Bearer JWT), with automatic 4s polling fallback on disconnect.
 */
export function useChatStream({
  url,
  useAuthHeader = false,
  onEvent,
  onPollFallback,
}: UseChatStreamOptions): void {
  const onEventRef = useRef(onEvent);
  const onPollRef = useRef(onPollFallback);

  useEffect(() => {
    onEventRef.current = onEvent;
  }, [onEvent]);

  useEffect(() => {
    onPollRef.current = onPollFallback;
  }, [onPollFallback]);

  useEffect(() => {
    if (!url) return;

    let cancelled = false;
    let pollTimer: number | null = null;
    let reconnectTimer: number | null = null;
    let source: EventSource | null = null;
    let abortController: AbortController | null = null;

    const startPolling = () => {
      if (pollTimer !== null || !onPollRef.current || cancelled) return;
      pollTimer = window.setInterval(() => {
        if (!cancelled) onPollRef.current?.();
      }, 4000);
    };

    const stopPolling = () => {
      if (pollTimer !== null) {
        window.clearInterval(pollTimer);
        pollTimer = null;
      }
    };

    if (!useAuthHeader) {
      try {
        source = new EventSource(url);
        source.onopen = () => stopPolling();
        const dispatch = (name: string) => (ev: MessageEvent) => {
          try {
            const parsed = JSON.parse(ev.data);
            onEventRef.current(name, parsed);
          } catch {
            // ignore malformed event payload
          }
        };
        source.addEventListener('message.created', dispatch('message.created'));
        source.addEventListener('conversation.updated', dispatch('conversation.updated'));
        source.onerror = () => {
          startPolling();
        };
      } catch {
        startPolling();
      }
    } else {
      const connectFetchStream = async (attempt = 0) => {
        if (cancelled) return;
        abortController = new AbortController();
        const token = tokenManager.getAccessToken();
        try {
          const resp = await fetch(url, {
            method: 'GET',
            headers: {
              Accept: 'text/event-stream',
              ...(token ? { Authorization: `Bearer ${token}` } : {}),
            },
            signal: abortController.signal,
          });
          if (!resp.ok || !resp.body) {
            throw new Error(`SSE HTTP ${resp.status}`);
          }
          stopPolling();
          const reader = resp.body.getReader();
          const decoder = new TextDecoder();
          let buffer = '';
          let currentEvent = 'message';

          while (!cancelled) {
            const { value, done } = await reader.read();
            if (done) break;
            buffer += decoder.decode(value, { stream: true });
            const blocks = buffer.split('\n\n');
            buffer = blocks.pop() ?? '';
            for (const block of blocks) {
              const lines = block.split('\n');
              let dataLine = '';
              currentEvent = 'message';
              for (const line of lines) {
                if (line.startsWith(':')) continue;
                if (line.startsWith('event:')) {
                  currentEvent = line.slice(6).trim();
                } else if (line.startsWith('data:')) {
                  dataLine += line.slice(5).trim();
                }
              }
              if (dataLine) {
                try {
                  onEventRef.current(currentEvent, JSON.parse(dataLine));
                } catch {
                  // ignore malformed JSON
                }
              }
            }
          }
          if (!cancelled) {
            startPolling();
            reconnectTimer = window.setTimeout(() => connectFetchStream(0), 2500);
          }
        } catch {
          if (cancelled) return;
          startPolling();
          const backoff = Math.min(15000, 2000 * Math.pow(1.5, attempt));
          reconnectTimer = window.setTimeout(() => connectFetchStream(attempt + 1), backoff);
        }
      };

      void connectFetchStream(0);
    }

    return () => {
      cancelled = true;
      stopPolling();
      if (reconnectTimer !== null) window.clearTimeout(reconnectTimer);
      source?.close();
      abortController?.abort();
    };
  }, [url, useAuthHeader]);
}
