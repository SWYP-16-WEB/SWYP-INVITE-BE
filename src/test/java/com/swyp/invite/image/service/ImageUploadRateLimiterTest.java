package com.swyp.invite.image.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ImageUploadRateLimiterTest {
    private static final Instant START = Instant.parse("2027-01-10T03:00:00Z");
    private final Clock clock = mock(Clock.class);
    private final ImageUploadRateLimiter limiter = new ImageUploadRateLimiter(clock);

    @BeforeEach
    void setUp() {
        now(0);
    }

    @Test
    void 최근_10분에서_빠진_요청만큼만_새로_허용한다() {
        limiter.acquire("a");
        now(60);
        for (int i = 0; i < 19; i++) {
            limiter.acquire("a");
        }
        now(599);
        assertLimited("a");
        now(600);
        limiter.acquire("a");
        assertLimited("a");
        now(660);
        for (int i = 0; i < 19; i++) {
            limiter.acquire("a");
        }
        assertLimited("a");
    }

    @Test
    void 동시에_마흔번_요청해도_스무번만_허용한다() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger allowed = new AtomicInteger();
        AtomicInteger denied = new AtomicInteger();
        try (var executor = Executors.newFixedThreadPool(8)) {
            var futures = IntStream.range(0, 40)
                    .mapToObj(i -> executor.submit(() -> {
                        if (!start.await(5, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("동시 요청 시작 실패");
                        }
                        try {
                            limiter.acquire("a");
                            allowed.incrementAndGet();
                        } catch (ApiException e) {
                            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
                            denied.incrementAndGet();
                        }
                        return true;
                    }))
                    .toList();
            start.countDown();
            for (var future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }
        assertThat(allowed).hasValue(20);
        assertThat(denied).hasValue(20);
    }

    @Test
    void 새_인스턴스에는_이전_횟수가_남지_않는다() {
        for (int i = 0; i < 20; i++) {
            limiter.acquire("a");
        }
        assertLimited("a");
        new ImageUploadRateLimiter(clock).acquire("a");
    }

    private void assertLimited(String ip) {
        assertThatThrownBy(() -> limiter.acquire(ip))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS));
    }

    private void now(long seconds) {
        given(clock.instant()).willReturn(START.plusSeconds(seconds));
    }
}
