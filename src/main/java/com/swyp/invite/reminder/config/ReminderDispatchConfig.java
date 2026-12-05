package com.swyp.invite.reminder.config;

import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.reminder.repository.ReminderDeliveryRepository;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.reminder.service.ReminderDispatchService;
import com.swyp.invite.reminder.service.ReminderDispatcher;
import com.swyp.invite.reminder.service.ReminderEmailSender;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "app.reminder.dispatcher", name = "enabled", havingValue = "true")
public class ReminderDispatchConfig {
    @Bean
    ReminderDispatcher reminderDispatcher(
            ReminderRepository reminders,
            ReminderDeliveryRepository deliveries,
            ReminderDispatchService dispatch,
            ReminderEmailSender sender,
            EventTimePolicy timePolicy) {
        return new ReminderDispatcher(reminders, deliveries, dispatch, sender, timePolicy);
    }
}
