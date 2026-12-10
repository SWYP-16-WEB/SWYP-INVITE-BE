package com.swyp.invite.rsvp.controller;

import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeAttemptLimiter;
import com.swyp.invite.rsvp.dto.RsvpSummaryResponse;
import com.swyp.invite.rsvp.service.HostRsvpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "참석현황 (관리 코드)")
@RestController
@RequestMapping("/api/v1/host/rsvps")
@RequiredArgsConstructor
public class HostRsvpController {

    private final HostRsvpService hostRsvpService;
    private final HostCodeAttemptLimiter hostCodeAttempts;

    @Operation(summary = "관리 코드로 참석현황 보기", description = "라이트 호스트가 로그인 없이 부름. 같은 IP에서 10분 안에 5번 틀리면 10분 동안 429")
    @ApiErrors({ErrorCode.HOST_CODE_INVALID, ErrorCode.EVENT_EXPIRED, ErrorCode.TOO_MANY_ATTEMPTS})
    @GetMapping
    public RsvpSummaryResponse getRsvps(
            @Parameter(description = "이벤트를 만들 때 받은 관리 코드. 소문자나 공백·하이픈이 섞여도 받음", required = true)
                    @RequestHeader(name = "X-Host-Code", required = false)
                    String hostCode,
            HttpServletRequest servletRequest) {
        return hostCodeAttempts.attempt(servletRequest.getRemoteAddr(), () -> hostRsvpService.getRsvps(hostCode));
    }
}
