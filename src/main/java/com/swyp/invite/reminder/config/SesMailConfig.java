package com.swyp.invite.reminder.config;

import com.swyp.invite.reminder.service.ReminderEmailSender;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.SesV2ClientBuilder;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "app.mail.ses", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(SesMailProperties.class)
class SesMailConfig {
    @Bean
    SesV2Client sesV2Client(SesMailProperties properties) {
        return clientBuilder(properties).build();
    }

    @Bean
    ReminderEmailSender reminderEmailSender(SesV2Client client, SesMailProperties properties) {
        return new ReminderEmailSender(client, properties.fromEmail());
    }

    static SesV2ClientBuilder clientBuilder(SesMailProperties properties) {
        return SesV2Client.builder()
                .region(Region.of(properties.region()))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(10))
                        .apiCallAttemptTimeout(Duration.ofSeconds(5))
                        .retryStrategy(retry -> retry.maxAttempts(1)));
    }
}
