package com.swyp.invite.checklist.dto;

import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.Texts;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

public record ChecklistGenerateRequest(
        @NotNull(message = "모임 유형을 골라 주세요") EventType eventType,
        @Size(max = 30, message = "모임 유형은 30자 이하로 입력해 주세요") String customEventType,

        @NotBlank(message = "제목을 입력해 주세요") @Size(max = 16, message = "제목은 16자 이하로 입력해 주세요")
        String title,

        OffsetDateTime eventAt,
        @Size(max = 16, message = "장소는 16자 이하로 입력해 주세요") String place) {

    public ChecklistGenerateRequest {
        customEventType = eventType == EventType.CUSTOM ? Texts.clean(customEventType) : null;
        title = Texts.clean(title);
        place = Texts.clean(place);
    }
}
