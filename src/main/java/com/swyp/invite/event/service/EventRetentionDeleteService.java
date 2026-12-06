package com.swyp.invite.event.service;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EventRetentionDeleteService {
    private final EventRepository events;
    private final EventTimePolicy timePolicy;

    @Transactional
    public Optional<Candidate> prepare(Long eventId) {
        return events.findByIdForUpdate(eventId)
                .filter(event -> timePolicy.evaluate(event).retentionEnded())
                .map(event -> {
                    requireExclusivePhoto(event);
                    return new Candidate(eventId, event.getEventAt(), event.getPhotoUrl());
                });
    }

    @Transactional
    public void complete(Candidate candidate) {
        events.findByIdForUpdate(candidate.eventId()).ifPresent(event -> {
            if (!timePolicy.evaluate(event).retentionEnded()
                    || !event.getEventAt().equals(candidate.eventAt())
                    || !Objects.equals(event.getPhotoUrl(), candidate.photoUrl())) {
                return;
            }
            requireExclusivePhoto(event);
            events.delete(event);
            events.flush();
        });
    }

    private void requireExclusivePhoto(Event event) {
        if (event.getPhotoUrl() != null && events.existsByPhotoUrlAndIdNot(event.getPhotoUrl(), event.getId())) {
            throw new IllegalStateException("Photo is referenced by another event");
        }
    }

    public record Candidate(Long eventId, LocalDateTime eventAt, String photoUrl) {
        @Override
        public String toString() {
            return "RetentionCandidate[eventId=" + eventId + "]";
        }
    }
}
