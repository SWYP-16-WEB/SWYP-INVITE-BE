package com.swyp.invite.reminder.entity;

import com.swyp.invite.event.entity.Event;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "reminders")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Reminder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Event event;

    private LocalDateTime remindAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private ReminderStatus status;

    private String title;

    private String message;

    private LocalDateTime dispatchStartedAt;

    private Integer targetCount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private ReminderDispatchResult dispatchResult;

    public void startDispatch(LocalDateTime now, int targetCount) {
        this.dispatchStartedAt = now;
        this.targetCount = targetCount;
    }

    public void finishDispatch(ReminderDispatchResult result) {
        this.status = ReminderStatus.SENT;
        this.dispatchResult = result;
    }

    public Reminder(Event event, LocalDateTime remindAt, String title, String message) {
        this.event = event;
        this.status = ReminderStatus.PENDING;
        this.remindAt = remindAt;
        this.title = title;
        this.message = message;
    }

    public void update(LocalDateTime remindAt, String title, String message) {
        this.remindAt = remindAt;
        this.title = title;
        this.message = message;
    }
}
