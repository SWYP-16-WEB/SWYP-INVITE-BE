package com.swyp.invite.checklist.controller;

import com.swyp.invite.checklist.dto.ChecklistGenerateRequest;
import com.swyp.invite.checklist.dto.ChecklistGenerateResponse;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.service.ChecklistGenerationService;
import com.swyp.invite.checklist.service.EventChecklistGenerationService;
import com.swyp.invite.global.security.LoginUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ChecklistGenerationController {

    private final ChecklistGenerationService service;
    private final EventChecklistGenerationService eventService;

    @PostMapping("/api/v1/checklist/generate")
    public ChecklistGenerateResponse generate(
            @AuthenticationPrincipal LoginUser loginUser, @Valid @RequestBody ChecklistGenerateRequest request) {
        return service.generate(loginUser.userId(), request);
    }

    @PostMapping("/api/v1/events/{eventId}/checklist/generate")
    public ResponseEntity<ChecklistResponse> generateForEvent(
            @PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        EventChecklistGenerationService.Saved saved = eventService.generateForEvent(eventId, loginUser.userId());
        return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(saved.checklist());
    }
}
