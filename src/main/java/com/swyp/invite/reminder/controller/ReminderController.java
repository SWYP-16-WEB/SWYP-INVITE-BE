package com.swyp.invite.reminder.controller;

import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeAttemptLimiter;
import com.swyp.invite.global.security.LoginUser;
import com.swyp.invite.reminder.dto.ReminderResponse;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.service.ReminderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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

@Tag(name = "리마인드")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ReminderController {
    private final ReminderService service;
    private final HostCodeAttemptLimiter hostCodeAttempts;

    @Operation(summary = "리마인드 조회 (회원)", description = "행사가 시작된 뒤에는 409")
    @SecurityRequirement(name = "session")
    @ApiResponse(responseCode = "200", description = "설정한 리마인드")
    @ApiResponse(responseCode = "204", description = "설정한 적이 없음", content = @Content)
    @ApiErrors({ErrorCode.UNAUTHENTICATED, ErrorCode.FORBIDDEN, ErrorCode.EVENT_NOT_FOUND, ErrorCode.REMINDER_CLOSED})
    @GetMapping("/events/{eventId}/reminder")
    public ResponseEntity<ReminderResponse> get(
            @PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        return service.get(eventId, loginUser.userId())
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "리마인드 설정 (회원)", description = "보낼 시각, 제목, 본문을 함께 보냄. 시각은 지금보다 뒤이고 행사 일시보다 앞이어야 함")
    @SecurityRequirement(name = "session")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.FORBIDDEN,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.EVENT_NOT_FOUND,
        ErrorCode.REMINDER_CLOSED,
        ErrorCode.REMINDER_ALREADY_SENT,
        ErrorCode.REMINDER_DISPATCH_STARTED
    })
    @PutMapping("/events/{eventId}/reminder")
    public ReminderResponse put(
            @PathVariable Long eventId,
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody ReminderWriteRequest request) {
        return service.put(eventId, loginUser.userId(), request);
    }

    @Operation(summary = "리마인드 조회 (관리 코드)", description = "라이트 호스트가 로그인 없이 부름")
    @ApiResponse(responseCode = "200", description = "설정한 리마인드")
    @ApiResponse(responseCode = "204", description = "설정한 적이 없음", content = @Content)
    @ApiErrors({ErrorCode.HOST_CODE_INVALID, ErrorCode.REMINDER_CLOSED, ErrorCode.TOO_MANY_ATTEMPTS})
    @GetMapping("/host/reminder")
    public ResponseEntity<ReminderResponse> getByHostCode(
            @Parameter(description = "이벤트를 만들 때 받은 관리 코드", required = true)
                    @RequestHeader(name = "X-Host-Code", required = false)
                    String hostCode,
            HttpServletRequest servletRequest) {
        return hostCodeAttempts
                .attempt(servletRequest.getRemoteAddr(), () -> service.getByHostCode(hostCode))
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @Operation(summary = "리마인드 설정 (관리 코드)", description = "라이트 호스트가 로그인 없이 부름")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.HOST_CODE_INVALID,
        ErrorCode.REMINDER_CLOSED,
        ErrorCode.REMINDER_ALREADY_SENT,
        ErrorCode.REMINDER_DISPATCH_STARTED,
        ErrorCode.TOO_MANY_ATTEMPTS
    })
    @PutMapping("/host/reminder")
    public ReminderResponse putByHostCode(
            @Parameter(description = "이벤트를 만들 때 받은 관리 코드", required = true)
                    @RequestHeader(name = "X-Host-Code", required = false)
                    String hostCode,
            @Valid @RequestBody ReminderWriteRequest request,
            HttpServletRequest servletRequest) {
        return hostCodeAttempts.attempt(servletRequest.getRemoteAddr(), () -> service.putByHostCode(hostCode, request));
    }
}
