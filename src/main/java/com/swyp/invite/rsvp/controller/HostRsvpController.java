package com.swyp.invite.rsvp.controller;

import com.swyp.invite.global.security.HostCodeAttemptLimiter;
import com.swyp.invite.rsvp.dto.RsvpSummaryResponse;
import com.swyp.invite.rsvp.service.HostRsvpService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/host/rsvps")
@RequiredArgsConstructor
public class HostRsvpController {

    private final HostRsvpService hostRsvpService;
    private final HostCodeAttemptLimiter hostCodeAttempts;

    @GetMapping
    public RsvpSummaryResponse getRsvps(
            @RequestHeader(name = "X-Host-Code", required = false) String hostCode, HttpServletRequest servletRequest) {
        return hostCodeAttempts.attempt(servletRequest.getRemoteAddr(), () -> hostRsvpService.getRsvps(hostCode));
    }
}
