package com.swyp.invite.event.controller;

import com.swyp.invite.event.dto.EventCreateRequest;
import com.swyp.invite.event.dto.EventCreateResponse;
import com.swyp.invite.event.dto.EventUpdateRequest;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.service.EventService;
import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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

@Tag(name = "이벤트 만들기·수정")
@RestController
@RequestMapping("/api/v1/events")
@RequiredArgsConstructor
public class EventController {

    private final EventService eventService;

    @Operation(
            summary = "이벤트 만들기",
            description = "로그인 없이 부르면 라이트 호스트의 이벤트가 되고 응답의 hostCode(관리 코드)는 이 응답에서 한 번만 줌. 체크리스트는 로그인한 회원만 함께 보낼 수 있음")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.USER_NOT_FOUND,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.FILE_TOO_LARGE,
        ErrorCode.UNSUPPORTED_FILE_TYPE
    })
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

    @Operation(
            summary = "초대장 수정",
            description =
                    "값을 항상 함께 보냄. 보내지 않은 선택 값은 지워짐. 사진을 그대로 두려면 내 모임 상세가 준 photoKey를 그대로 보냄. 행사 다음 날 00:00(KST)부터는 수정할 수 없음")
    @SecurityRequirement(name = "session")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.FORBIDDEN,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.EVENT_NOT_FOUND,
        ErrorCode.EVENT_ENDED,
        ErrorCode.FILE_TOO_LARGE,
        ErrorCode.UNSUPPORTED_FILE_TYPE
    })
    @PutMapping("/{eventId}")
    public MyEventDetailResponse update(
            @PathVariable Long eventId,
            @AuthenticationPrincipal LoginUser loginUser,
            @Valid @RequestBody EventUpdateRequest request) {
        return eventService.update(eventId, loginUser.userId(), request);
    }
}
