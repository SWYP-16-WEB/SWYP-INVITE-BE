package com.swyp.invite.checklist.controller;

import com.swyp.invite.checklist.dto.ChecklistGenerateRequest;
import com.swyp.invite.checklist.dto.ChecklistGenerateResponse;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.service.ChecklistGenerationService;
import com.swyp.invite.checklist.service.EventChecklistGenerationService;
import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "AI 체크리스트")
@SecurityRequirement(name = "session")
@RestController
@RequiredArgsConstructor
public class ChecklistGenerationController {

    private final ChecklistGenerationService service;
    private final EventChecklistGenerationService eventService;

    @Operation(
            summary = "AI 체크리스트 생성 (이벤트를 만들기 전)",
            description = "항목 8개를 돌려주고 저장하지 않음. 최대 10초 걸릴 수 있음. 회원마다 10분에 10번까지")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.TOO_MANY_ATTEMPTS,
        ErrorCode.AI_GENERATION_FAILED
    })
    @PostMapping("/api/v1/checklist/generate")
    public ChecklistGenerateResponse generate(
            @AuthenticationPrincipal LoginUser loginUser, @Valid @RequestBody ChecklistGenerateRequest request) {
        return service.generate(loginUser.userId(), request);
    }

    @Operation(summary = "AI 체크리스트 생성·저장 (이벤트를 만든 뒤)", description = "이벤트마다 한 번만 만듦. 최대 10초 걸릴 수 있음")
    @ApiResponse(responseCode = "201", description = "새로 만들어 저장함")
    @ApiResponse(responseCode = "200", description = "저장된 목록을 돌려줌. AI를 부르지 않으며, 이미 만든 적이 있고 항목이 없으면 빈 배열")
    @ApiErrors({
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.FORBIDDEN,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.EVENT_NOT_FOUND,
        ErrorCode.EVENT_ENDED,
        ErrorCode.TOO_MANY_ATTEMPTS,
        ErrorCode.AI_GENERATION_FAILED
    })
    @PostMapping("/api/v1/events/{eventId}/checklist/generate")
    public ResponseEntity<ChecklistResponse> generateForEvent(
            @PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        EventChecklistGenerationService.Saved saved = eventService.generateForEvent(eventId, loginUser.userId());
        return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(saved.checklist());
    }
}
