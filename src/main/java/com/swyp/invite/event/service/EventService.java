package com.swyp.invite.event.service;

import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
import com.swyp.invite.event.dto.EventCreateRequest;
import com.swyp.invite.event.dto.EventCreateResponse;
import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.dto.EventUpdateRequest;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeVerifier;
import com.swyp.invite.image.service.UploadedPhotoVerifier;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderStatus;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EventService {

    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final ChecklistItemRepository checklistItemRepository;
    private final ReminderRepository reminderRepository;
    private final HostCodeVerifier hostCodeVerifier;
    private final UploadedPhotoVerifier uploadedPhotoVerifier;
    private final EventTimePolicy eventTimePolicy;

    @Transactional
    public EventCreateResponse create(Long userId, EventCreateRequest request) {
        if (userId == null
                && request.checklistItems() != null
                && !request.checklistItems().isEmpty()) {
            throw new ApiException(ErrorCode.UNAUTHENTICATED);
        }
        User host = userId == null
                ? null
                : userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        String hostCode = host == null ? EventCodes.hostCode() : null;
        String photoUrl = photoUrl(request.photoKey());
        Event event = eventRepository.save(Event.builder()
                .hostUser(host)
                .hostCodeHash(hostCode == null ? null : hostCodeVerifier.hash(hostCode))
                .shareCode(EventCodes.shareCode())
                .eventType(request.eventType())
                .eventTypeCustom(request.customEventType())
                .title(request.title())
                .eventAt(kst(request.eventAt()))
                .place(request.place())
                .rsvpDeadline(request.rsvpDeadline())
                .photoUrl(photoUrl)
                .fee(request.fee() == null ? null : request.fee().intValueExact())
                .settlementInfo(request.settlementInfo())
                .build());
        if (request.checklistItems() != null && !request.checklistItems().isEmpty()) {
            event.recordChecklistGeneration();
            checklistItemRepository.saveAll(request.checklistItems().stream()
                    .map(item -> {
                        ChecklistItem saved = new ChecklistItem(event, item.content(), item.memo(), item.purchaseUrl());
                        saved.changeDone(Boolean.TRUE.equals(item.isDone()));
                        return saved;
                    })
                    .toList());
        }
        ReminderWriteRequest reminder = request.reminder();
        if (reminder != null) {
            reminderRepository.save(
                    new Reminder(event, kst(reminder.reminderAt()), reminder.title(), reminder.message()));
        }
        return new EventCreateResponse(event.getId(), event.getShareCode(), hostCode);
    }

    @Transactional
    public MyEventDetailResponse update(Long eventId, Long userId, EventUpdateRequest request) {
        Event event = eventRepository
                .findByIdForUpdate(eventId)
                .orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND));
        if (event.getHostUser() == null || !event.getHostUser().getId().equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        LocalDateTime now = eventTimePolicy.now();
        EventTimePolicy.Status status = eventTimePolicy.evaluate(event, now);
        if (status.retentionEnded()) {
            throw new ApiException(ErrorCode.EVENT_NOT_FOUND);
        }
        if (status.eventStatus() == EventStatus.DONE) {
            throw new ApiException(ErrorCode.EVENT_ENDED);
        }
        LocalDateTime eventAt = kst(request.eventAt());
        boolean eventAtChanged = !eventAt.equals(event.getEventAt());
        if (eventAtChanged && !eventAt.isAfter(now)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "eventAt", "일시는 지금보다 뒤여야 합니다");
        }
        LocalDate rsvpDeadline = request.rsvpDeadline();
        if (rsvpDeadline != null
                && !rsvpDeadline.equals(event.getRsvpDeadline())
                && rsvpDeadline.isBefore(now.toLocalDate())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "rsvpDeadline", "응답 마감일은 오늘부터 고를 수 있습니다");
        }
        if (eventAtChanged && rsvpDeadline != null && rsvpDeadline.isAfter(eventAt.toLocalDate())) {
            rsvpDeadline = null;
        }
        String photoUrl = keepsPhoto(event, request.photoKey()) ? event.getPhotoUrl() : photoUrl(request.photoKey());
        if (eventAtChanged) {
            reminderRepository
                    .findByEventId(eventId)
                    .filter(reminder ->
                            reminder.getStatus() == ReminderStatus.PENDING && reminder.getDispatchStartedAt() == null)
                    .ifPresent(reminderRepository::delete);
        }
        event.update(
                request.title(),
                eventAt,
                request.place(),
                rsvpDeadline,
                request.fee() == null ? null : request.fee().intValueExact(),
                request.settlementInfo(),
                photoUrl,
                now);
        EventTimePolicy.Status updated = eventTimePolicy.evaluate(event, now);
        return MyEventDetailResponse.from(event, updated.eventStatus(), updated.expired(), null);
    }

    private static boolean keepsPhoto(Event event, String photoKey) {
        return photoKey != null
                && event.getPhotoUrl() != null
                && URI.create(event.getPhotoUrl()).getPath().equals("/" + photoKey);
    }

    private String photoUrl(String photoKey) {
        if (photoKey == null) {
            return null;
        }
        String photoUrl = uploadedPhotoVerifier.verify(photoKey);
        if (eventRepository.existsByPhotoUrl(photoUrl)) {
            throw UploadedPhotoVerifier.invalidKey();
        }
        return photoUrl;
    }

    private static LocalDateTime kst(OffsetDateTime time) {
        return time.atZoneSameInstant(TimeConfig.KST).toLocalDateTime();
    }
}
