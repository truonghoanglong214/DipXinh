package com.dipxinh.shared.util;

import com.dipxinh.shared.exception.TooManyRequestsException;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lightweight in-memory sliding-window IP rate limiter for public storefront endpoints.
 */
public final class SlidingWindowIpRateLimiter {

    private final int maxRequests;
    private final Duration window;
    private final ConcurrentHashMap<String, Deque<Instant>> buckets = new ConcurrentHashMap<>();

    public SlidingWindowIpRateLimiter(int maxRequests, Duration window) {
        this.maxRequests = maxRequests;
        this.window = window;
    }

    public void enforce(String clientIp, Instant now, String errorCode, String message) {
        if (!tryAcquire(clientIp, now)) {
            throw new TooManyRequestsException(errorCode, message);
        }
    }

    public boolean tryAcquire(String key, Instant now) {
        if (key == null || key.isBlank()) {
            return true;
        }
        Instant cutoff = now.minus(window);
        if (buckets.size() > 1000) {
            buckets.entrySet().removeIf(entry -> {
                synchronized (entry.getValue()) {
                    while (!entry.getValue().isEmpty() && entry.getValue().peekFirst().isBefore(cutoff)) {
                        entry.getValue().pollFirst();
                    }
                    return entry.getValue().isEmpty();
                }
            });
        }
        Deque<Instant> timestamps = buckets.computeIfAbsent(key.trim(), k -> new ArrayDeque<>());
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(cutoff)) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= maxRequests) {
                return false;
            }
            timestamps.addLast(now);
            return true;
        }
    }
}
