package com.swyp.invite.event.config;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventExpiryCleanupJob;
import com.swyp.invite.event.service.EventExpiryCleanupService;
import com.swyp.invite.event.service.EventTimePolicy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "app.event.expiry-cleanup", name = "enabled", havingValue = "true")
public class EventExpiryCleanupConfig {
    @Bean
    EventExpiryCleanupJob eventExpiryCleanupJob(
            EventRepository events, EventExpiryCleanupService cleanup, EventTimePolicy timePolicy) {
        return new EventExpiryCleanupJob(events, cleanup, timePolicy);
    }
}
