package com.swyp.invite.event.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record MyEventsRequest(
        EventStatus status,
        @Min(0) Integer page,
        @Min(1) @Max(50) Integer size) {
    public MyEventsRequest {
        page = page == null ? 0 : page;
        size = size == null ? 10 : size;
    }
}
