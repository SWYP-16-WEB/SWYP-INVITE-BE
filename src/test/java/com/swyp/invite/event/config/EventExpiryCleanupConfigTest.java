package com.swyp.invite.event.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventExpiryCleanupJob;
import com.swyp.invite.event.service.EventExpiryCleanupService;
import com.swyp.invite.event.service.EventTimePolicy;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class EventExpiryCleanupConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(EventExpiryCleanupConfig.class)
            .withBean(EventRepository.class, () -> mock(EventRepository.class))
            .withBean(EventExpiryCleanupService.class, () -> mock(EventExpiryCleanupService.class))
            .withBean(EventTimePolicy.class, () -> mock(EventTimePolicy.class));

    @Test
    void 기본값은_비활성화하여_서버_시작만으로_데이터를_지우지_않는다() {
        runner.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(EventExpiryCleanupJob.class));
    }

    @Test
    void 명시적으로_활성화하면_예약_작업을_만든다() {
        runner.withPropertyValues("app.event.expiry-cleanup.enabled=true")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(EventExpiryCleanupJob.class));
    }
}
