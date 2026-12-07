package com.swyp.invite.checklist.service;

import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.dto.ChecklistItemWriteRequest;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ChecklistService {
    private static final int MAX_ITEMS = 50;
    private final EventRepository eventRepository;
    private final ChecklistItemRepository itemRepository;
    private final EventTimePolicy timePolicy;

    @Transactional(readOnly = true)
    public ChecklistResponse getChecklist(Long eventId, Long userId) {
        Event event = requireOwnedEvent(eventId, userId, false);
        if (timePolicy.evaluate(event).retentionEnded()) {
            throw new ApiException(ErrorCode.EVENT_NOT_FOUND);
        }
        return new ChecklistResponse(itemRepository.findAllByEventIdOrderByIdAsc(eventId).stream()
                .map(ChecklistItemResponse::from)
                .toList());
    }

    @Transactional
    public ChecklistItemResponse addItem(Long eventId, Long userId, ChecklistItemWriteRequest request) {
        Event event = requireEditableEvent(eventId, userId);
        if (itemRepository.countByEventId(eventId) >= MAX_ITEMS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        ChecklistItem item =
                itemRepository.save(new ChecklistItem(event, request.content(), request.memo(), request.purchaseUrl()));
        return ChecklistItemResponse.from(item);
    }

    @Transactional
    public ChecklistItemResponse updateItem(Long eventId, Long itemId, Long userId, ChecklistItemWriteRequest request) {
        requireEditableEvent(eventId, userId);
        ChecklistItem item = requireItem(eventId, itemId);
        item.updateContent(request.content(), request.memo(), request.purchaseUrl());
        return ChecklistItemResponse.from(item);
    }

    @Transactional
    public ChecklistItemResponse changeDone(Long eventId, Long itemId, Long userId, boolean done) {
        requireEditableEvent(eventId, userId);
        ChecklistItem item = requireItem(eventId, itemId);
        item.changeDone(done);
        return ChecklistItemResponse.from(item);
    }

    @Transactional
    public void deleteItem(Long eventId, Long itemId, Long userId) {
        requireEditableEvent(eventId, userId);
        itemRepository.delete(requireItem(eventId, itemId));
    }

    private Event requireOwnedEvent(Long eventId, Long userId, boolean forUpdate) {
        Event event = (forUpdate ? eventRepository.findByIdForUpdate(eventId) : eventRepository.findById(eventId))
                .orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND));
        if (event.getHostUser() == null || !event.getHostUser().getId().equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        return event;
    }

    private Event requireEditableEvent(Long eventId, Long userId) {
        Event event = requireOwnedEvent(eventId, userId, true);
        EventTimePolicy.Status status = timePolicy.evaluate(event);
        if (status.retentionEnded()) {
            throw new ApiException(ErrorCode.EVENT_NOT_FOUND);
        }
        if (status.eventStatus() == EventStatus.DONE) {
            throw new ApiException(ErrorCode.EVENT_ENDED);
        }
        return event;
    }

    private ChecklistItem requireItem(Long eventId, Long itemId) {
        return itemRepository
                .findByIdAndEventId(itemId, eventId)
                .orElseThrow(() -> new ApiException(ErrorCode.CHECKLIST_ITEM_NOT_FOUND));
    }
}
