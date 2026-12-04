package com.swyp.invite.rsvp.dto;

import com.swyp.invite.reminder.dto.ReminderSummaryStatus;
import java.time.OffsetDateTime;
import java.util.List;

public record RsvpSummaryResponse(
        String title,
        OffsetDateTime eventAt,
        ReminderSummaryStatus reminderStatus,
        long attendingCount,
        long declinedCount,
        List<RsvpResponse> rsvps) {}
