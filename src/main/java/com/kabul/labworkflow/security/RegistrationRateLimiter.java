package com.kabul.labworkflow.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * Limits how many patient accounts one IP address may register per hour
 * (default 5), so the public registration form cannot be used to flood the
 * user table. In memory, per instance - like {@link LoginRateLimiter}.
 */
@Component
public class RegistrationRateLimiter {

    private static final Duration WINDOW = Duration.ofHours(1);

    private final int maxPerWindow;
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    public RegistrationRateLimiter(@Value("${app.registration.max-per-hour:5}") int maxPerWindow) {
        this.maxPerWindow = maxPerWindow;
    }

    /** Records this attempt and returns false when the IP has used up its quota. */
    public boolean tryAcquire(String clientIp) {
        long now = System.currentTimeMillis();
        Deque<Long> times = attempts.computeIfAbsent(clientIp, k -> new ArrayDeque<>());
        synchronized (times) {
            while (!times.isEmpty() && now - times.peekFirst() > WINDOW.toMillis()) {
                times.pollFirst();
            }
            if (times.size() >= maxPerWindow) {
                return false;
            }
            times.addLast(now);
            return true;
        }
    }

    @Scheduled(fixedDelay = 600_000)
    public void purgeIdle() {
        long now = System.currentTimeMillis();
        attempts.entrySet().removeIf(e -> {
            synchronized (e.getValue()) {
                return e.getValue().isEmpty() || now - e.getValue().peekLast() > WINDOW.toMillis();
            }
        });
    }
}
