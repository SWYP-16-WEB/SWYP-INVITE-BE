package com.swyp.invite.image.config;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.image.service.PhotoRemover;
import com.swyp.invite.image.service.UnattachedPhotoCleanupJob;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import software.amazon.awssdk.services.s3.S3Client;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "app.image.unattached-cleanup", name = "enabled", havingValue = "true")
class UnattachedPhotoCleanupConfig {

    private static final int MAX_DELETIONS_PER_RUN = 500;

    @Bean
    UnattachedPhotoCleanupJob unattachedPhotoCleanupJob(
            @Qualifier("photoS3Client") S3Client s3,
            @Value("${S3_BUCKET:}") String bucket,
            @Value("${AWS_REGION:ap-northeast-2}") String region,
            PhotoRemover remover,
            EventRepository events,
            Clock clock) {
        return new UnattachedPhotoCleanupJob(s3, bucket, region, remover, events, clock, MAX_DELETIONS_PER_RUN);
    }
}
