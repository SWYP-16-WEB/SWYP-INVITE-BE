package com.swyp.invite.event.controller;

import com.swyp.invite.event.dto.EventCreateRequest;
import com.swyp.invite.event.dto.EventCreateResponse;
import com.swyp.invite.event.dto.EventUpdateRequest;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.service.EventService;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.LoginUser;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class EventController {

    private final EventService eventService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventCreateResponse create(
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody EventCreateRequest request,
            HttpServletRequest servletRequest,
            HttpServletResponse servletResponse) {
        if (loginUser == null
                && servletRequest.getRequestedSessionId() != null
                && !servletRequest.isRequestedSessionIdValid()) {
            Cookie cookie = new Cookie("JSESSIONID", "");
            cookie.setPath("/");
            cookie.setMaxAge(0);
            servletResponse.addCookie(cookie);
            throw new ApiException(ErrorCode.UNAUTHENTICATED);
        }
        return eventService.create(loginUser == null ? null : loginUser.userId(), request);
    }

    @PutMapping("/{eventId}")
    public MyEventDetailResponse update(
            @PathVariable Long eventId,
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody EventUpdateRequest request) {
        return eventService.update(eventId, loginUser.userId(), request);
    }
}
