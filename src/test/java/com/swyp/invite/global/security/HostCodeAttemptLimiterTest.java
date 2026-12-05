package com.swyp.invite.global.security;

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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HostCodeAttemptLimiterTest {
    private static final Instant START = Instant.parse("2027-01-10T03:00:00Z");
    private final Clock clock = mock(Clock.class);
    private final HostCodeAttemptLimiter limiter = new HostCodeAttemptLimiter(clock);

    @BeforeEach
    void setUp() {
        now(0);
    }

    @Test
    void 다섯번째_실패부터_429이며_차단중에는_검증을_호출하지_않는다() {
        for (int i = 0; i < 4; i++) {
            assertThat(fail("192.0.2.1")).isEqualTo(ErrorCode.HOST_CODE_INVALID);
        }
        assertThat(fail("192.0.2.1")).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(() -> limiter.attempt("192.0.2.1", calls::incrementAndGet))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS));
        assertThat(calls).hasValue(0);
        assertThat(limiter.attempt("192.0.2.2", () -> "허용")).isEqualTo("허용");
    }

    @Test
    void 성공_요청과_다른_업무_오류는_실패_기록을_초기화하거나_증가시키지_않는다() {
        for (int i = 0; i < 4; i++) {
            fail("192.0.2.1");
        }
        assertThat(limiter.attempt("192.0.2.1", () -> "성공")).isEqualTo("성공");
        assertThatThrownBy(() -> limiter.attempt("192.0.2.1", () -> {
                    throw new ApiException(ErrorCode.REMINDER_CLOSED);
                }))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REMINDER_CLOSED));
        assertThat(fail("192.0.2.1")).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
    }

    @Test
    void 최근_10분에서_벗어난_실패는_집계에서_빠진다() {
        for (int i = 0; i < 4; i++) {
            now(i * 120);
            fail("192.0.2.1");
        }
        now(600);
        assertThat(fail("192.0.2.1")).isEqualTo(ErrorCode.HOST_CODE_INVALID);
        now(601);
        assertThat(fail("192.0.2.1")).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
    }

    @Test
    void 차단_중_요청은_기간을_연장하지_않고_정확히_10분부터_재시도할_수_있다() {
        for (int i = 0; i < 5; i++) {
            fail("192.0.2.1");
        }
        now(599);
        assertThat(fail("192.0.2.1")).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS);
        now(600);
        assertThat(limiter.attempt("192.0.2.1", () -> "재시도")).isEqualTo("재시도");
        assertThat(fail("192.0.2.1")).isEqualTo(ErrorCode.HOST_CODE_INVALID);
    }

    @Test
    void 동시에_실패해도_최초_네_실패만_401이고_나머지는_429다() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger invalid = new AtomicInteger();
        AtomicInteger limited = new AtomicInteger();
        try (var executor = Executors.newFixedThreadPool(8)) {
            var futures = java.util.stream.IntStream.range(0, 20)
                    .mapToObj(i -> executor.submit(() -> {
                        if (!start.await(5, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("동시 요청 시작 실패");
                        }
                        ErrorCode code = fail("192.0.2.1");
                        if (code == ErrorCode.HOST_CODE_INVALID) {
                            invalid.incrementAndGet();
                        } else if (code == ErrorCode.TOO_MANY_ATTEMPTS) {
                            limited.incrementAndGet();
                        }
                        return code;
                    }))
                    .toList();
            start.countDown();
            for (var future : futures) {
                future.get(10, TimeUnit.SECONDS);
            }
        }
        assertThat(invalid).hasValue(4);
        assertThat(limited).hasValue(16);
    }

    @Test
    void 만료된_IP_기록을_다음_요청에서_정리한다() {
        for (int i = 1; i <= 30; i++) {
            fail("192.0.2." + i);
        }
        now(601);
        limiter.attempt("198.51.100.1", () -> "허용");
        assertThat((java.util.Map<?, ?>)
                        org.springframework.test.util.ReflectionTestUtils.getField(limiter, "attempts"))
                .isEmpty();
    }

    private ErrorCode fail(String ip) {
        try {
            limiter.attempt(ip, () -> {
                throw new ApiException(ErrorCode.HOST_CODE_INVALID);
            });
            throw new AssertionError("실패 요청이 허용됐습니다");
        } catch (ApiException e) {
            return e.getErrorCode();
        }
    }

    private void now(long seconds) {
        given(clock.instant()).willReturn(START.plusSeconds(seconds));
    }
}
