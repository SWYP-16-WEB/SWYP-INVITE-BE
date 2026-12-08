package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AiGenerationRateLimiterTest {

    private static final Instant START = Instant.parse("2027-01-10T03:00:00Z");

    private final Clock clock = mock(Clock.class);

    private final AiGenerationRateLimiter limiter = new AiGenerationRateLimiter(clock);

    @Test
    void 한_회원이_십_분_안에_열_번까지_부를_수_있고_열한_번째는_TOO_MANY_ATTEMPTS다() {
        now(START);
        for (int i = 0; i < 10; i++) {
            limiter.acquire(7L);
        }

        assertBlocked(7L);
        assertThatCode(() -> limiter.acquire(8L)).doesNotThrowAnyException();
    }

    @Test
    void 십_분이_지난_호출은_세지_않는다() {
        now(START);
        for (int i = 0; i < 10; i++) {
            limiter.acquire(7L);
        }
        now(START.plusSeconds(599));
        assertBlocked(7L);

        now(START.plusSeconds(600));

        assertThatCode(() -> limiter.acquire(7L)).doesNotThrowAnyException();
    }

    @Test
    void 거절된_호출은_횟수에_넣지_않는다() {
        now(START);
        for (int i = 0; i < 10; i++) {
            limiter.acquire(7L);
        }
        now(START.plusSeconds(300));
        assertBlocked(7L);
        assertBlocked(7L);

        now(START.plusSeconds(600));

        assertThatCode(() -> limiter.acquire(7L)).doesNotThrowAnyException();
    }

    private void assertBlocked(Long userId) {
        assertThatThrownBy(() -> limiter.acquire(userId))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS));
    }

    private void now(Instant instant) {
        given(clock.instant()).willReturn(instant);
    }
}
