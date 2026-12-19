package com.dipxinh.support.internal.application.port.out;

import java.util.UUID;

/**
 * Outbound port for realtime SSE streaming (keeps Application layer free of Spring SseEmitter).
 */
public interface ChatEventStreamPort {
    void publishToConversation(UUID conversationId, String eventName, Object payload);

    void publishToShop(UUID shopId, String eventName, Object payload);
}
