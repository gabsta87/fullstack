package com.directory.service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory sliding window: at most {@code maxEvents} per key within {@code window} (lost on restart, acceptable). */
public class RateLimiter {

    private final int maxEvents;
    private final Duration window;
    private final Clock clock;
    private final Map<String, Deque<Long>> events = new ConcurrentHashMap<>();

    public RateLimiter(int maxEvents, Duration window, Clock clock) {
        this.maxEvents = maxEvents;
        this.window = window;
        this.clock = clock;
    }

    /** Records the event if allowed. @return false when the limit is reached */
    public boolean tryAcquire(String key) {
        Deque<Long> deque = events.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (deque) {
            long oldest = clock.millis() - window.toMillis();
            while (!deque.isEmpty() && deque.peekFirst() < oldest) deque.pollFirst();
            if (deque.size() >= maxEvents) return false;
            deque.addLast(clock.millis());
            return true;
        }
    }

    public void clear() {
        events.clear();
    }
}
