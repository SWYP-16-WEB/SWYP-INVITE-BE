package com.swyp.invite.event.controller;

import com.swyp.invite.event.dto.InvitationResponse;
import com.swyp.invite.event.service.InvitationService;
import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "초대장 (게스트)")
@RestController
@RequestMapping("/api/v1/invitations")
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;

    @Operation(summary = "초대장 조회", description = "로그인 없이 공유 링크의 코드로 부름. 행사 시작 48시간 뒤부터는 410")
    @ApiErrors({ErrorCode.INVITATION_NOT_FOUND, ErrorCode.EVENT_EXPIRED})
    @GetMapping("/{shareCode}")
    public InvitationResponse getInvitation(@PathVariable String shareCode) {
        return invitationService.getInvitation(shareCode);
    }
}
