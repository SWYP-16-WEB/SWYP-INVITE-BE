package com.swyp.invite.reminder.service;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeVerifier;
import com.swyp.invite.reminder.dto.ReminderResponse;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderStatus;
import com.swyp.invite.reminder.repository.ReminderRepository;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReminderService {
    private final EventRepository events;
    private final ReminderRepository reminders;
    private final EventTimePolicy timePolicy;
    private final HostCodeVerifier hostCodes;

    @Transactional(readOnly = true)
    public Optional<ReminderResponse> get(Long eventId, Long userId) {
        Event event = requireOwned(events.findById(eventId), userId);
        requireOpen(event);
        return reminders.findByEventId(eventId).map(ReminderResponse::from);
    }

    @Transactional
    public ReminderResponse put(Long eventId, Long userId, ReminderWriteRequest request) {
        Event event = requireOwned(events.findByIdForUpdate(eventId), userId);
        return save(event, request);
    }

    @Transactional(readOnly = true)
    public Optional<ReminderResponse> getByHostCode(String rawCode) {
        Event event = requireLight(events.findByHostCodeHash(hostCodes.hash(rawCode)));
        requireOpen(event);
        return reminders.findByEventId(event.getId()).map(ReminderResponse::from);
    }

    @Transactional
    public ReminderResponse putByHostCode(String rawCode, ReminderWriteRequest request) {
        Event event = requireLight(events.findByHostCodeHashForUpdate(hostCodes.hash(rawCode)));
        return save(event, request);
    }

    private Event requireOwned(Optional<Event> result, Long userId) {
        Event event = result.orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND));
        if (event.getHostUser() == null || !event.getHostUser().getId().equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        return event;
    }

    private Event requireLight(Optional<Event> result) {
        return result.filter(event -> event.getHostUser() == null)
                .orElseThrow(() -> new ApiException(ErrorCode.HOST_CODE_INVALID));
    }

    private LocalDateTime requireOpen(Event event) {
        LocalDateTime now = timePolicy.now();
        if (!now.isBefore(event.getEventAt())) {
            throw new ApiException(ErrorCode.REMINDER_CLOSED);
        }
        return now;
    }

    private ReminderResponse save(Event event, ReminderWriteRequest request) {
        LocalDateTime now = requireOpen(event);
        Optional<Reminder> current = reminders.findByEventId(event.getId());
        if (current.isPresent() && current.get().getStatus() == ReminderStatus.SENT) {
            throw new ApiException(ErrorCode.REMINDER_ALREADY_SENT);
        }
        if (current.isPresent() && current.get().getDispatchStartedAt() != null) {
            throw new ApiException(ErrorCode.REMINDER_DISPATCH_STARTED);
        }
        OffsetDateTime requestedAt = request.reminderAt();
        if (requestedAt.getNano() != 0
                || !requestedAt.isAfter(now.atZone(TimeConfig.KST).toOffsetDateTime())
                || !requestedAt.isBefore(
                        event.getEventAt().atZone(TimeConfig.KST).toOffsetDateTime())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        LocalDateTime remindAt = requestedAt.atZoneSameInstant(TimeConfig.KST).toLocalDateTime();
        Reminder reminder;
        if (current.isPresent()) {
            reminder = current.get();
            reminder.update(remindAt, request.title(), request.message());
        } else {
            reminder = reminders.save(new Reminder(event, remindAt, request.title(), request.message()));
        }
        return ReminderResponse.from(reminder);
    }
}
