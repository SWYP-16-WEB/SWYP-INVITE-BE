package com.swyp.invite.reminder.dto;

import com.swyp.invite.reminder.entity.ReminderStatus;

public enum ReminderSummaryStatus {
    NONE,
    PENDING,
    SENT;

    public static ReminderSummaryStatus from(ReminderStatus status) {
        return switch (status) {
            case PENDING -> PENDING;
            case SENT -> SENT;
        };
    }
}
