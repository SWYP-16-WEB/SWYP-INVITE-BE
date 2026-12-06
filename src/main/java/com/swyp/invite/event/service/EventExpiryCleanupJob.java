package com.swyp.invite.event.service;

import com.swyp.invite.event.repository.EventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@RequiredArgsConstructor
public class EventExpiryCleanupJob {
    private final EventRepository events;
    private final EventExpiryCleanupService cleanup;
    private final EventTimePolicy timePolicy;

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void runOnce() {
        for (Long eventId :
                events.findExpiredContactCandidateIds(timePolicy.now().minusHours(48), PageRequest.of(0, 100))) {
            try {
                cleanup.cleanup(eventId);
            } catch (RuntimeException failure) {
                log.warn(
                        "Event expiry cleanup deferred: eventId={}, errorType={}",
                        eventId,
                        failure.getClass().getSimpleName());
            }
        }
    }
}
