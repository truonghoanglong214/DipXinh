package com.dipxinh.support.internal.infrastructure.sse;

import com.dipxinh.support.internal.application.port.out.ChatEventStreamPort;
import com.dipxinh.support.internal.web.ChatSseStreamRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe in-memory SSE broker for single-instance VPS deployment.
 * Emits 25s keepalive comments to survive Nginx/proxy idle timeouts.
 */
@Component
public class InMemoryChatSseBrokerAdapter implements ChatEventStreamPort, ChatSseStreamRegistry {

    private static final long EMITTER_TIMEOUT_MS = 30L * 60L * 1000L; // 30 minutes

    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> conversationEmitters = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> shopEmitters = new ConcurrentHashMap<>();

    @Override
    public SseEmitter subscribeConversation(UUID conversationId) {
        return register(conversationEmitters, conversationId);
    }

    @Override
    public SseEmitter subscribeShop(UUID shopId) {
        return register(shopEmitters, shopId);
    }

    @Override
    public void publishToConversation(UUID conversationId, String eventName, Object payload) {
        broadcast(conversationEmitters, conversationId, eventName, payload);
    }

    @Override
    public void publishToShop(UUID shopId, String eventName, Object payload) {
        broadcast(shopEmitters, shopId, eventName, payload);
    }

    @Scheduled(fixedRate = 25_000L)
    public void sendHeartbeats() {
        heartbeatMap(conversationEmitters);
        heartbeatMap(shopEmitters);
    }

    private SseEmitter register(ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> map, UUID key) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list = map.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);

        Runnable cleanup = () -> {
            list.remove(emitter);
            if (list.isEmpty()) {
                map.remove(key, list);
            }
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().comment("connected"));
        } catch (IOException ex) {
            cleanup.run();
        }
        return emitter;
    }

    private void broadcast(
        ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> map,
        UUID key,
        String eventName,
        Object payload
    ) {
        List<SseEmitter> list = map.get(key);
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (Exception ex) {
                list.remove(emitter);
            }
        }
    }

    private void heartbeatMap(ConcurrentHashMap<UUID, CopyOnWriteArrayList<SseEmitter>> map) {
        for (Map.Entry<UUID, CopyOnWriteArrayList<SseEmitter>> entry : map.entrySet()) {
            CopyOnWriteArrayList<SseEmitter> list = entry.getValue();
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event().comment("keepalive"));
                } catch (Exception ex) {
                    list.remove(emitter);
                }
            }
            if (list.isEmpty()) {
                map.remove(entry.getKey(), list);
            }
        }
    }
}
