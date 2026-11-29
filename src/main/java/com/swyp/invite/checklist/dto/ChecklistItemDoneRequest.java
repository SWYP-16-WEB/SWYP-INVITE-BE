package com.swyp.invite.checklist.dto;

import jakarta.validation.constraints.NotNull;

public record ChecklistItemDoneRequest(
        @NotNull(message = "완료 여부를 입력해 주세요") Boolean isDone) {}
