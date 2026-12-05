package com.swyp.invite.reminder.controller;

import com.swyp.invite.global.security.HostCodeAttemptLimiter;
import com.swyp.invite.global.security.LoginUser;
import com.swyp.invite.reminder.dto.ReminderResponse;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.service.ReminderService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReminderController {
    private final ReminderService service;
    private final HostCodeAttemptLimiter hostCodeAttempts;

    @GetMapping("/events/{eventId}/reminder")
    public ResponseEntity<ReminderResponse> get(
            @PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        return service.get(eventId, loginUser.userId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/events/{eventId}/reminder")
    public ReminderResponse put(
            @PathVariable Long eventId,
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody ReminderWriteRequest request) {
        return service.put(eventId, loginUser.userId(), request);
    }

    @GetMapping("/host/reminder")
    public ResponseEntity<ReminderResponse> getByHostCode(
            @RequestHeader(name = "X-Host-Code", required = false) String hostCode, HttpServletRequest servletRequest) {
        return hostCodeAttempts
                .attempt(servletRequest.getRemoteAddr(), () -> service.getByHostCode(hostCode))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping("/host/reminder")
    public ReminderResponse putByHostCode(
            @RequestHeader(name = "X-Host-Code", required = false) String hostCode,
            @Valid @RequestBody ReminderWriteRequest request,
            HttpServletRequest servletRequest) {
        return hostCodeAttempts.attempt(servletRequest.getRemoteAddr(), () -> service.putByHostCode(hostCode, request));
    }
}
