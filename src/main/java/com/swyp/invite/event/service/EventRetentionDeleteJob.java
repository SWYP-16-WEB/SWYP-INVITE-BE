package com.swyp.invite.event.service;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.image.service.S3PhotoDeletionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@RequiredArgsConstructor
public class EventRetentionDeleteJob {
    private final EventRepository events;
    private final EventRetentionDeleteService deletion;
    private final S3PhotoDeletionService photos;
    private final EventTimePolicy timePolicy;
    private long afterId;

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void runOnce() {
        var now = timePolicy.now();
        var candidates = events.findRetentionEndedIds(now, afterId, PageRequest.of(0, 100));
        if (candidates.isEmpty() && afterId != 0) {
            afterId = 0;
            candidates = events.findRetentionEndedIds(now, afterId, PageRequest.of(0, 100));
        }
        for (Long eventId : candidates) {
            afterId = eventId;
            try {
                deletion.prepare(eventId).ifPresent(candidate -> {
                    if (candidate.photoUrl() != null) {
                        photos.delete(candidate.photoUrl());
                    }
                    deletion.complete(candidate);
                });
            } catch (RuntimeException failure) {
                log.warn(
                        "Event retention deletion deferred: eventId={}, errorType={}",
                        eventId,
                        failure.getClass().getSimpleName());
            }
        }
    }
}
