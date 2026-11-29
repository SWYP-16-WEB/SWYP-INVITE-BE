package com.swyp.invite.checklist.service;

import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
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
    private final EventRepository eventRepository;
    private final ChecklistItemRepository itemRepository;
    private final EventTimePolicy timePolicy;

    @Transactional(readOnly = true)
    public ChecklistResponse getChecklist(Long eventId, Long userId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND));
        if (event.getHostUser() == null || !event.getHostUser().getId().equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        if (timePolicy.evaluate(event).retentionEnded()) {
            throw new ApiException(ErrorCode.EVENT_NOT_FOUND);
        }
        return new ChecklistResponse(itemRepository.findAllByEventIdOrderByIdAsc(eventId).stream()
                .map(ChecklistItemResponse::from)
                .toList());
    }
}
