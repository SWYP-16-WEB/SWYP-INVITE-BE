package com.swyp.invite.event.controller;

import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.dto.MyEventsRequest;
import com.swyp.invite.event.dto.MyEventsResponse;
import com.swyp.invite.event.service.MyEventService;
import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "내 모임")
@SecurityRequirement(name = "session")
@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class MyEventController {
    private final MyEventService service;

    @Operation(summary = "내 모임 목록", description = "본인이 주최한 이벤트만 나옴. items와 hasNext를 주고 전체 개수는 주지 않음")
    @ApiErrors({ErrorCode.VALIDATION_FAILED, ErrorCode.UNAUTHENTICATED})
    @GetMapping
    public MyEventsResponse getEvents(
            @ParameterObject @Valid @ModelAttribute MyEventsRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return service.getEvents(loginUser.userId(), request);
    }

    @Operation(summary = "내 모임 상세", description = "초대장 수정에서 사진을 그대로 두려면 여기서 받은 photoKey를 그대로 돌려보냄")
    @ApiErrors({ErrorCode.UNAUTHENTICATED, ErrorCode.FORBIDDEN, ErrorCode.EVENT_NOT_FOUND})
    @GetMapping("/{eventId}")
    public MyEventDetailResponse getEvent(@PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        return service.getEvent(eventId, loginUser.userId());
    }
}
