package com.swyp.invite.event.dto;

import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.Texts;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@ValidEventCreate
public record EventCreateRequest(
        @NotNull(message = "모임 유형을 골라 주세요") EventType eventType,

        @Size(max = 30, message = "모임 유형은 30자 이하로 입력해 주세요") String customEventType,

        @NotBlank(message = "제목을 입력해 주세요") @Size(max = 16, message = "제목은 16자 이하로 입력해 주세요")
        String title,

        @NotNull(message = "일시를 입력해 주세요") OffsetDateTime eventAt,

        @NotBlank(message = "장소를 입력해 주세요") @Size(max = 16, message = "장소는 16자 이하로 입력해 주세요")
        String place,

        LocalDate rsvpDeadline,

        @Positive(message = "참가비는 1원부터 9,999,999원까지 정수로 입력해 주세요")
        @Digits(integer = 7, fraction = 0, message = "참가비는 1원부터 9,999,999원까지 정수로 입력해 주세요")
        BigDecimal fee,

        @Size(max = 40, message = "정산정보는 40자 이하로 입력해 주세요") String settlementInfo,

        String photoKey,

        @Size(max = 50, message = "체크리스트는 50개까지 담을 수 있습니다")
        List<@NotNull(message = "체크리스트 항목이 비어 있습니다") @Valid EventChecklistItemRequest> checklistItems,

        @Valid ReminderWriteRequest reminder) {

    public EventCreateRequest {
        customEventType = eventType == EventType.CUSTOM ? Texts.clean(customEventType) : null;
        title = Texts.clean(title);
        place = Texts.clean(place);
        settlementInfo = Texts.clean(settlementInfo);
        photoKey = Texts.clean(photoKey);
    }
}
