package com.swyp.invite.reminder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;

public record ReminderWriteRequest(
        @NotNull(message = "예약 시각을 입력해 주세요") OffsetDateTime reminderAt,

        @NotBlank(message = "제목을 입력해 주세요") @Size(max = 28, message = "제목은 28자 이하로 입력해 주세요")
        String title,

        @NotBlank(message = "본문을 입력해 주세요") @Size(max = 81, message = "본문은 81자 이하로 입력해 주세요")
        String message) {}
