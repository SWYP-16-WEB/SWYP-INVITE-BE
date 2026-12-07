package com.swyp.invite.event.dto;

import com.swyp.invite.global.Texts;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record EventUpdateRequest(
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

        String photoKey) {

    public EventUpdateRequest {
        title = Texts.clean(title);
        place = Texts.clean(place);
        settlementInfo = Texts.clean(settlementInfo);
        photoKey = Texts.clean(photoKey);
    }
}
