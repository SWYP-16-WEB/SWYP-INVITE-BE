package com.swyp.invite.checklist.controller;

import com.swyp.invite.checklist.dto.ChecklistGenerateRequest;
import com.swyp.invite.checklist.dto.ChecklistGenerateResponse;
import com.swyp.invite.checklist.service.ChecklistGenerationService;
import com.swyp.invite.global.security.LoginUser;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ChecklistGenerationController {

    private final ChecklistGenerationService service;

    @PostMapping("/api/v1/checklist/generate")
    public ChecklistGenerateResponse generate(
            @AuthenticationPrincipal LoginUser loginUser, @Valid @RequestBody ChecklistGenerateRequest request) {
        return service.generate(loginUser.userId(), request);
    }
}
