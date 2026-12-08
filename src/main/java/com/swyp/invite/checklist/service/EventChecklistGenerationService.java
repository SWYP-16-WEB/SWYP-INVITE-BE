package com.swyp.invite.checklist.service;

import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class EventChecklistGenerationService {

    private final EventRepository eventRepository;
    private final ChecklistItemRepository itemRepository;
    private final EventTimePolicy timePolicy;
    private final AiGenerationRateLimiter rateLimiter;
    private final ChecklistGenerator generator;
    private final TransactionTemplate transactions;

    public record Saved(boolean created, ChecklistResponse checklist) {}

    private record Inspected(Event event, ChecklistResponse stored) {}

    public Saved generateForEvent(Long eventId, Long userId) {
        Inspected first = transactions.execute(status -> inspect(eventId, userId, false));
        if (first.stored() != null) {
            return new Saved(false, first.stored());
        }
        rateLimiter.acquire(userId);
        Event source = first.event();
        List<String> contents = generator.generate(
                source.getEventType(),
                source.getEventTypeCustom(),
                source.getTitle(),
                source.getEventAt(),
                source.getPlace());
        return transactions.execute(status -> {
            Inspected locked = inspect(eventId, userId, true);
            if (locked.stored() != null) {
                return new Saved(false, locked.stored());
            }
            List<ChecklistItem> saved = itemRepository.saveAll(contents.stream()
                    .map(content -> new ChecklistItem(locked.event(), content, null, null))
                    .toList());
            locked.event().recordChecklistGeneration();
            return new Saved(true, response(saved));
        });
    }

    private Inspected inspect(Long eventId, Long userId, boolean forUpdate) {
        Event event = (forUpdate ? eventRepository.findByIdForUpdate(eventId) : eventRepository.findById(eventId))
                .orElseThrow(() -> new ApiException(ErrorCode.EVENT_NOT_FOUND));
        if (event.getHostUser() == null || !event.getHostUser().getId().equals(userId)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        EventTimePolicy.Status status = timePolicy.evaluate(event);
        if (status.retentionEnded()) {
            throw new ApiException(ErrorCode.EVENT_NOT_FOUND);
        }
        if (status.eventStatus() == EventStatus.DONE) {
            throw new ApiException(ErrorCode.EVENT_ENDED);
        }
        List<ChecklistItem> items = itemRepository.findAllByEventIdOrderByIdAsc(eventId);
        boolean settled = !items.isEmpty() || event.getChecklistGenerationCount() > 0;
        return new Inspected(event, settled ? response(items) : null);
    }

    private static ChecklistResponse response(List<ChecklistItem> items) {
        return new ChecklistResponse(
                items.stream().map(ChecklistItemResponse::from).toList());
    }
}
