package com.swyp.invite.event.service;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.rsvp.repository.RsvpRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EventExpiryCleanupService {
    private final EventRepository events;
    private final RsvpRepository rsvps;
    private final EventTimePolicy timePolicy;

    @Transactional
    public void cleanup(Long eventId) {
        events.findByIdForUpdate(eventId).ifPresent(event -> {
            if (!timePolicy.evaluate(event).expired()) {
                return;
            }
            event.clearSettlementInfo();
            rsvps.clearEmailsByEventId(eventId);
        });
    }
}
