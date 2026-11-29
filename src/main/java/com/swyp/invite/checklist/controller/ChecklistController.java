package com.swyp.invite.checklist.controller;

import com.swyp.invite.checklist.dto.ChecklistItemDoneRequest;
import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.dto.ChecklistItemWriteRequest;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.service.ChecklistService;
import com.swyp.invite.global.security.LoginUser;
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

@RestController
@RequestMapping("/api/v1/events/{eventId}/checklist")
@RequiredArgsConstructor
public class ChecklistController {
    private final ChecklistService service;

    @GetMapping
    public ChecklistResponse getChecklist(@PathVariable Long eventId, @AuthenticationPrincipal LoginUser loginUser) {
        return service.getChecklist(eventId, loginUser.userId());
    }

    @PostMapping("/items")
    public ResponseEntity<ChecklistItemResponse> addItem(
            @PathVariable Long eventId,
            @Valid @RequestBody ChecklistItemWriteRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addItem(eventId, loginUser.userId(), request));
    }

    @PutMapping("/items/{itemId}")
    public ChecklistItemResponse updateItem(
            @PathVariable Long eventId,
            @PathVariable Long itemId,
            @Valid @RequestBody ChecklistItemWriteRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return service.updateItem(eventId, itemId, loginUser.userId(), request);
    }

    @PatchMapping("/items/{itemId}")
    public ChecklistItemResponse changeDone(
            @PathVariable Long eventId,
            @PathVariable Long itemId,
            @Valid @RequestBody ChecklistItemDoneRequest request,
            @AuthenticationPrincipal LoginUser loginUser) {
        return service.changeDone(eventId, itemId, loginUser.userId(), request.isDone());
    }

    @DeleteMapping("/items/{itemId}")
    public ResponseEntity<Void> deleteItem(
            @PathVariable Long eventId, @PathVariable Long itemId, @AuthenticationPrincipal LoginUser loginUser) {
        service.deleteItem(eventId, itemId, loginUser.userId());
        return ResponseEntity.noContent().build();
    }
}
