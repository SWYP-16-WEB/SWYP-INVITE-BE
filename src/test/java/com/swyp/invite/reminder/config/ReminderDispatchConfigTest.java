package com.swyp.invite.reminder.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.reminder.repository.ReminderDeliveryRepository;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.reminder.service.ReminderDispatchService;
import com.swyp.invite.reminder.service.ReminderDispatcher;
import com.swyp.invite.reminder.service.ReminderEmailSender;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ReminderDispatchConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ReminderDispatchConfig.class)
            .withBean(ReminderRepository.class, () -> mock(ReminderRepository.class))
            .withBean(ReminderDeliveryRepository.class, () -> mock(ReminderDeliveryRepository.class))
            .withBean(ReminderDispatchService.class, () -> mock(ReminderDispatchService.class))
            .withBean(EventTimePolicy.class, () -> mock(EventTimePolicy.class));

    @Test
    void 기본_비활성화이면_전송기_없이_시작하고_예약작업은_만들지_않는다() {
        runner.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(ReminderDispatcher.class));
    }

    @Test
    void 작업을_켜도_SES_전송기가_없으면_시작에_실패한다() {
        runner.withPropertyValues("app.reminder.dispatcher.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void 활성화와_전송기가_모두_있으면_예약작업을_만든다() {
        runner.withPropertyValues("app.reminder.dispatcher.enabled=true")
                .withBean(ReminderEmailSender.class, () -> mock(ReminderEmailSender.class))
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(ReminderDispatcher.class));
    }
}
