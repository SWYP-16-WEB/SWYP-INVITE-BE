package com.swyp.invite.event.dto;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.TimeConfig;
import java.time.OffsetDateTime;

public record MyEventResponse(
        Long eventId,
        EventType eventType,
        String customEventType,
        String title,
        OffsetDateTime eventAt,
        EventStatus status) {
    public static MyEventResponse from(Event event, EventStatus status) {
        return new MyEventResponse(
                event.getId(),
                event.getEventType(),
                event.getEventType() == EventType.CUSTOM ? event.getEventTypeCustom() : null,
                event.getTitle(),
                event.getEventAt().atZone(TimeConfig.KST).toOffsetDateTime(),
                status);
    }
}
