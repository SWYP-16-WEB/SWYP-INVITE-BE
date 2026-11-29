package com.swyp.invite.event.dto;

import java.util.List;

public record MyEventsResponse(List<MyEventResponse> items, boolean hasNext) {}
