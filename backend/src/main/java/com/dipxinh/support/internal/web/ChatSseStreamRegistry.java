package com.dipxinh.support.internal.web;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

/**
 * Web-layer SSE subscription contract implemented by infrastructure SSE broker adapter
 * (keeps web controllers decoupled from infrastructure classes per ArchUnit rule).
 */
public interface ChatSseStreamRegistry {
    SseEmitter subscribeConversation(UUID conversationId);

    SseEmitter subscribeShop(UUID shopId);
}
