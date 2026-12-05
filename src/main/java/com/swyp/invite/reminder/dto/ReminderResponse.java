package com.swyp.invite.reminder.dto;

import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.reminder.entity.Reminder;
import java.time.OffsetDateTime;

public record ReminderResponse(OffsetDateTime reminderAt, String title, String message) {
    public static ReminderResponse from(Reminder reminder) {
        return new ReminderResponse(
                reminder.getRemindAt().atZone(TimeConfig.KST).toOffsetDateTime(),
                reminder.getTitle(),
                reminder.getMessage());
    }
}
