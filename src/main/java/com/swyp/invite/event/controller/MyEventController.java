package com.swyp.invite.event.controller;

import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.dto.MyEventsRequest;
import com.swyp.invite.event.dto.MyEventsResponse;
import com.swyp.invite.event.service.MyEventService;
import com.swyp.invite.global.security.LoginUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class MyEventController {
    private final MyEventService service;

    @GetMapping
    public MyEventsResponse getEvents(
            @Valid @ModelAttribute MyEventsRequest request, @AuthenticationPrincipal LoginUser loginUser) {
        return service.getEvents(loginUser.userId(), request);
    }

    @GetMapping("/{eventId}")
    public MyEventDetailResponse getEvent(@PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        return service.getEvent(eventId, loginUser.userId());
    }
}
