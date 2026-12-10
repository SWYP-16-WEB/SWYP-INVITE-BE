package com.swyp.invite.rsvp.controller;

import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.LoginUser;
import com.swyp.invite.rsvp.dto.RsvpCreateRequest;
import com.swyp.invite.rsvp.dto.RsvpSummaryResponse;
import com.swyp.invite.rsvp.service.RsvpService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "참석 응답·참석현황")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RsvpController {

    private final RsvpService rsvpService;

    @Operation(summary = "참석현황 보기 (회원)", description = "참석·불참 인원과 응답 목록. 행사 시작 48시간 뒤부터는 410")
    @SecurityRequirement(name = "session")
    @ApiErrors({ErrorCode.UNAUTHENTICATED, ErrorCode.FORBIDDEN, ErrorCode.EVENT_NOT_FOUND, ErrorCode.EVENT_EXPIRED})
    @GetMapping("/events/{eventId}/rsvps")
    public RsvpSummaryResponse getRsvps(@PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        return rsvpService.getRsvps(eventId, loginUser.userId());
    }

    @Operation(summary = "참석 응답 남기기", description = "게스트가 로그인 없이 부름. 응답 마감일과 행사일 중 빠른 날까지 받음")
    @ApiErrors({ErrorCode.VALIDATION_FAILED, ErrorCode.INVITATION_NOT_FOUND, ErrorCode.RSVP_CLOSED})
    @PostMapping("/invitations/{shareCode}/rsvps")
    @ResponseStatus(HttpStatus.CREATED)
    public void createRsvp(@PathVariable String shareCode, @Valid @RequestBody RsvpCreateRequest request) {
        rsvpService.createRsvp(shareCode, request);
    }
}
