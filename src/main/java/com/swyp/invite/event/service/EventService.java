package com.swyp.invite.event.service;

import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
import com.swyp.invite.event.dto.EventCreateRequest;
import com.swyp.invite.event.dto.EventCreateResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeVerifier;
import com.swyp.invite.image.service.UploadedPhotoVerifier;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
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
        if (request.checklistItems() != null) {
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
