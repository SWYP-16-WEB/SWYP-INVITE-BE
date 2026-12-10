package com.swyp.invite.image.service;

import com.swyp.invite.event.repository.EventRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;

@Slf4j
@RequiredArgsConstructor
public class UnattachedPhotoCleanupJob {

    private static final String PREFIX = "invitations/";
    private static final Duration MIN_AGE = Duration.ofDays(1);

    private final S3Client s3;
    private final String bucket;
    private final String region;
    private final PhotoRemover remover;
    private final EventRepository events;
    private final Clock clock;
    private final int maxDeletions;

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void runOnce() {
        if (bucket.isBlank()) {
            log.warn("Unattached photo cleanup skipped: bucket is not set");
            return;
        }
        if (!events.existsByPhotoUrlIsNotNull()) {
            log.warn("Unattached photo cleanup skipped: no event has a photo");
            return;
        }
        Instant cutoff = clock.instant().minus(MIN_AGE);
        int deleted = 0;
        int failed = 0;
        String token = null;
        do {
            ListObjectsV2Response page = s3.listObjectsV2(ListObjectsV2Request.builder()
                    .bucket(bucket)
                    .prefix(PREFIX)
                    .continuationToken(token)
                    .build());
            for (S3Object object : page.contents()) {
                if (deleted >= maxDeletions) {
                    log.warn("Unattached photo cleanup stopped at the limit: deleted={}, failed={}", deleted, failed);
                    return;
                }
                if (!isOld(object, cutoff) || isAttached(object.key())) {
                    continue;
                }
                try {
                    remover.delete(UploadedPhotoVerifier.urlOf(bucket, region, object.key()));
                    deleted++;
                } catch (RuntimeException failure) {
                    failed++;
                    log.warn(
                            "Unattached photo cleanup deferred: errorType={}",
                            failure.getClass().getSimpleName());
                }
            }
            token = Boolean.TRUE.equals(page.isTruncated()) ? page.nextContinuationToken() : null;
        } while (token != null);
        log.info("Unattached photo cleanup finished: deleted={}, failed={}", deleted, failed);
    }

    private boolean isOld(S3Object object, Instant cutoff) {
        return object.lastModified() != null && object.lastModified().isBefore(cutoff);
    }

    private boolean isAttached(String key) {
        return events.existsByPhotoUrl(UploadedPhotoVerifier.urlOf(bucket, region, key))
                || events.existsByPhotoUrlEndingWith("/" + key);
    }
}
