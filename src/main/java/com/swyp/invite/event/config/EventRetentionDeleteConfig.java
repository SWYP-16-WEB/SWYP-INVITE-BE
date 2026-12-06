package com.swyp.invite.event.config;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventRetentionDeleteJob;
import com.swyp.invite.event.service.EventRetentionDeleteService;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.image.service.S3PhotoDeletionService;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(EventRetentionDeleteProperties.class)
@ConditionalOnProperty(prefix = "app.event.retention-delete", name = "enabled", havingValue = "true")
public class EventRetentionDeleteConfig {
    @Bean
    S3Client retentionS3Client(EventRetentionDeleteProperties properties) {
        return S3Client.builder()
                .region(Region.of(properties.region()))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(10))
                        .apiCallAttemptTimeout(Duration.ofSeconds(5))
                        .retryStrategy(retry -> retry.maxAttempts(1)))
                .build();
    }

    @Bean
    S3PhotoDeletionService s3PhotoDeletionService(
            @Qualifier("retentionS3Client") S3Client client, EventRetentionDeleteProperties properties) {
        return new S3PhotoDeletionService(client, properties.bucket(), properties.region());
    }

    @Bean
    EventRetentionDeleteJob eventRetentionDeleteJob(
            EventRepository events,
            EventRetentionDeleteService deletion,
            S3PhotoDeletionService photos,
            EventTimePolicy timePolicy) {
        return new EventRetentionDeleteJob(events, deletion, photos, timePolicy);
    }
}
