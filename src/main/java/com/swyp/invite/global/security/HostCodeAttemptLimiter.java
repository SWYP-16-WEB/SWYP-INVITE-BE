package com.swyp.invite.global.security;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class HostCodeAttemptLimiter {
    private static final int MAX_FAILURES = 5;
    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final Duration BLOCK = Duration.ofMinutes(10);
    private static final Duration CLEANUP_INTERVAL = Duration.ofMinutes(1);
    private final Clock clock;
    private final ConcurrentHashMap<String, AttemptWindow> attempts = new ConcurrentHashMap<>();
    private final AtomicReference<Instant> nextCleanup = new AtomicReference<>(Instant.MIN);

    public <T> T attempt(String clientIp, Supplier<T> action) {
        Instant now = clock.instant();
        cleanUp(now);
        AttemptWindow current = attempts.get(clientIp);
        if (current != null && current.blockedAt(now)) {
            throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS);
        }
        try {
            return action.get();
        } catch (ApiException e) {
            if (e.getErrorCode() == ErrorCode.HOST_CODE_INVALID && recordFailure(clientIp, clock.instant())) {
                throw new ApiException(ErrorCode.TOO_MANY_ATTEMPTS);
            }
            throw e;
        }
    }

    private boolean recordFailure(String ip, Instant now) {
        AtomicBoolean blocked = new AtomicBoolean();
        attempts.compute(ip, (key, current) -> {
            if (current != null && current.blockedAt(now)) {
                blocked.set(true);
                return current;
            }
            List<Instant> failures = new ArrayList<>();
            if (current != null) {
                current.failures().stream()
                        .filter(at -> at.isAfter(now.minus(WINDOW)))
                        .forEach(failures::add);
            }
            failures.add(now);
            blocked.set(failures.size() >= MAX_FAILURES);
            return new AttemptWindow(List.copyOf(failures), blocked.get() ? now.plus(BLOCK) : null);
        });
        return blocked.get();
    }

    private void cleanUp(Instant now) {
        Instant next = nextCleanup.get();
        if (now.isBefore(next) || !nextCleanup.compareAndSet(next, now.plus(CLEANUP_INTERVAL))) {
            return;
        }
        attempts.forEach((ip, ignored) -> attempts.computeIfPresent(
                ip,
                (key, current) -> !current.blockedAt(now)
                                && current.failures().stream().noneMatch(at -> at.isAfter(now.minus(WINDOW)))
                        ? null
                        : current));
    }

    private record AttemptWindow(List<Instant> failures, Instant blockedUntil) {
        boolean blockedAt(Instant now) {
            return blockedUntil != null && now.isBefore(blockedUntil);
        }
    }
}
