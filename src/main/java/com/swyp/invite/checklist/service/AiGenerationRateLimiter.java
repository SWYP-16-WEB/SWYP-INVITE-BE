package com.swyp.invite.checklist.service;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class AiGenerationRateLimiter {

    private static final int MAX_REQUESTS = 10;
    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final Duration CLEANUP_INTERVAL = Duration.ofMinutes(1);

    private final Clock clock;
    private final ConcurrentHashMap<Long, ArrayDeque<Instant>> requests = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> nextCleanup = new AtomicReference<>(Instant.MIN);

    public void acquire(Long userId) {
        cleanUp(clock.instant());
        requests.compute(userId, (id, current) -> {
            Instant now = clock.instant();
            ArrayDeque<Instant> window = current == null ? new ArrayDeque<>() : current;
            removeExpired(window, now);
            if (window.size() >= MAX_REQUESTS) {
                throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS);
            }
            window.addLast(now);
            return window;
        });
    }

    private void cleanUp(Instant now) {
        Instant next = nextCleanup.get();
        if (now.isBefore(next) || !nextCleanup.compareAndSet(next, now.plus(CLEANUP_INTERVAL))) {
            return;
        }
        requests.forEach((id, ignored) -> requests.computeIfPresent(id, (key, window) -> {
            removeExpired(window, now);
            return window.isEmpty() ? null : window;
        }));
    }

    private void removeExpired(ArrayDeque<Instant> window, Instant now) {
        Instant cutoff = now.minus(WINDOW);
        while (!window.isEmpty() && !window.peekFirst().isAfter(cutoff)) {
            window.removeFirst();
        }
    }
}
