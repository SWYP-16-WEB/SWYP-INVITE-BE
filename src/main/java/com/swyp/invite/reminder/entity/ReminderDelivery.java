package com.swyp.invite.reminder.entity;

import com.swyp.invite.rsvp.entity.Rsvp;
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
@Table(name = "reminder_deliveries")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReminderDelivery {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reminder_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Reminder reminder;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rsvp_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Rsvp rsvp;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private DeliveryStatus status;

    private int attemptCount;
    private LocalDateTime nextAttemptAt;
    private LocalDateTime lastAttemptAt;
    private String sesMessageId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private DeliveryFailureCode failureCode;

    public ReminderDelivery(Reminder reminder, Rsvp rsvp, LocalDateTime now) {
        this.reminder = reminder;
        this.rsvp = rsvp;
        this.status = DeliveryStatus.PENDING;
        this.nextAttemptAt = now;
    }

    public void claim(LocalDateTime now, LocalDateTime leaseUntil) {
        status = DeliveryStatus.SENDING;
        attemptCount++;
        lastAttemptAt = now;
        nextAttemptAt = leaseUntil;
    }

    public void succeed(String messageId) {
        status = DeliveryStatus.SENT;
        sesMessageId = messageId;
        failureCode = null;
        nextAttemptAt = null;
        rsvp.recordReminderResult(true);
    }

    public void fail(DeliveryFailureCode code, LocalDateTime retryAt) {
        failureCode = code;
        nextAttemptAt = retryAt;
        status = retryAt == null ? DeliveryStatus.FAILED : DeliveryStatus.PENDING;
        if (retryAt == null) {
            rsvp.recordReminderResult(false);
        }
    }
}
