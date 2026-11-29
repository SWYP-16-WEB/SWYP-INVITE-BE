package com.swyp.invite.event.service;

import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.dto.MyEventResponse;
import com.swyp.invite.event.dto.MyEventsRequest;
import com.swyp.invite.event.dto.MyEventsResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.repository.RsvpRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MyEventService {
    private final EventRepository eventRepository;
    private final RsvpRepository rsvpRepository;
    private final EventTimePolicy timePolicy;

    public MyEventsResponse getEvents(Long userId, MyEventsRequest request) {
        LocalDateTime now = timePolicy.now();
        Slice<Event> events = eventRepository.findMyEvents(
                userId,
                now,
                now.toLocalDate().atStartOfDay(),
                request.status() == null ? null : request.status().name(),
                request.status() == EventStatus.IN_PROGRESS,
                PageRequest.of(request.page(), request.size()));
        return new MyEventsResponse(
                events.stream()
                        .map(event -> MyEventResponse.from(
                                event, timePolicy.evaluate(event, now).eventStatus()))
                        .toList(),
                events.hasNext());
    }

    public MyEventDetailResponse getEvent(Long eventId, Long userId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND));
        if (event.getHostUser() == null || !event.getHostUser().getId().equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        EventTimePolicy.Status status = timePolicy.evaluate(event);
        if (status.retentionEnded()) {
            throw new ApiException(ErrorCode.EVENT_NOT_FOUND);
        }
        Long attendingCount = status.eventStatus() == EventStatus.DONE
                ? rsvpRepository.countByEventIdAndAttendance(eventId, Attendance.ATTENDING)
                : null;
        return MyEventDetailResponse.from(event, status.eventStatus(), status.expired(), attendingCount);
    }
}
