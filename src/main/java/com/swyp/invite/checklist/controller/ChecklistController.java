package com.swyp.invite.checklist.controller;

import com.swyp.invite.checklist.dto.ChecklistItemDoneRequest;
import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.dto.ChecklistItemWriteRequest;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.service.ChecklistService;
import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.LoginUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "준비보드")
@SecurityRequirement(name = "session")
@RestController
@RequestMapping("/api/v1/events/{eventId}/checklist")
@RequiredArgsConstructor
public class ChecklistController {
    private final ChecklistService service;

    @Operation(summary = "준비보드 조회", description = "저장된 항목 전체를 만든 순서대로 줌. 항목이 없으면 빈 배열")
    @ApiErrors({ErrorCode.UNAUTHENTICATED, ErrorCode.FORBIDDEN, ErrorCode.EVENT_NOT_FOUND})
    @GetMapping
    public ChecklistResponse getChecklist(@PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        return service.getChecklist(eventId, loginUser.userId());
    }

    @Operation(summary = "항목 추가", description = "모임당 50개까지. 이미 50개면 400")
    @ApiResponse(responseCode = "201", description = "만들어진 항목")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.FORBIDDEN,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.EVENT_NOT_FOUND,
        ErrorCode.EVENT_ENDED
    })
    @PostMapping("/items")
    public ResponseEntity<ChecklistItemResponse> addItem(
            @PathVariable Long eventId,
            @Valid @RequestBody ChecklistItemWriteRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addItem(eventId, loginUser.userId(), request));
    }

    @Operation(summary = "항목 수정", description = "항목명, 메모, 구매링크를 항상 함께 보냄. 보내지 않은 선택 값은 지워짐")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.FORBIDDEN,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.EVENT_NOT_FOUND,
        ErrorCode.CHECKLIST_ITEM_NOT_FOUND,
        ErrorCode.EVENT_ENDED
    })
    @PutMapping("/items/{itemId}")
    public ChecklistItemResponse updateItem(
            @PathVariable Long eventId,
            @PathVariable Long itemId,
            @Valid @RequestBody ChecklistItemWriteRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return service.updateItem(eventId, itemId, loginUser.userId(), request);
    }

    @Operation(summary = "완료 체크", description = "isDone에 원하는 상태를 보냄")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.FORBIDDEN,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.EVENT_NOT_FOUND,
        ErrorCode.CHECKLIST_ITEM_NOT_FOUND,
        ErrorCode.EVENT_ENDED
    })
    @PatchMapping("/items/{itemId}")
    public ChecklistItemResponse changeDone(
            @PathVariable Long eventId,
            @PathVariable Long itemId,
            @Valid @RequestBody ChecklistItemDoneRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return service.changeDone(eventId, itemId, loginUser.userId(), request.isDone());
    }

    @Operation(summary = "항목 삭제")
    @ApiResponse(responseCode = "204", description = "지움", content = @Content)
    @ApiErrors({
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.FORBIDDEN,
        ErrorCode.CSRF_TOKEN_INVALID,
        ErrorCode.EVENT_NOT_FOUND,
        ErrorCode.CHECKLIST_ITEM_NOT_FOUND,
        ErrorCode.EVENT_ENDED
    })
    @DeleteMapping("/items/{itemId}")
    public ResponseEntity<Void> deleteItem(
            @PathVariable Long eventId, @PathVariable Long itemId, @AuthenticationPrincipal LoginUser loginUser) {
        service.deleteItem(eventId, itemId, loginUser.userId());
        return ResponseEntity.noContent().build();
    }
}
