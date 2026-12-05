package com.swyp.invite.reminder.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.Rsvp;
import jakarta.persistence.PersistenceException;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class ReminderDeliveryTest extends EntityTestSupport {
    private final LocalDateTime now = LocalDateTime.of(2027, 1, 10, 12, 0);

    @Test
    void 예약과_응답의_발송_기록은_유일하고_조회시_참조를_복원한다() {
        ReminderDelivery first = persist(delivery());
        em.flush();
        em.clear();
        ReminderDelivery found = em.find(ReminderDelivery.class, first.getId());
        assertThat(found.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(found.getAttemptCount()).isZero();
        assertThat(found.getRsvp().getEmail()).isEqualTo("guest@example.com");
        assertThatThrownBy(() -> {
                    em.persist(new ReminderDelivery(found.getReminder(), found.getRsvp(), now));
                    em.flush();
                })
                .isInstanceOf(PersistenceException.class);
    }

    @Test
    void 예약을_지우면_발송_기록도_지우고_응답은_유지한다() {
        ReminderDelivery delivery = persist(delivery());
        em.flush();
        Long responseId = delivery.getRsvp().getId();
        em.remove(delivery.getReminder());
        em.flush();
        em.clear();
        assertThat(count("reminder_deliveries")).isZero();
        assertThat(em.find(Rsvp.class, responseId)).isNotNull();
    }

    @Test
    void 최대_두_번_이상의_시도_횟수는_DB에서도_거절한다() {
        ReminderDelivery delivery = persist(delivery());
        em.flush();
        assertThatThrownBy(() -> em.createNativeQuery("update reminder_deliveries set attempt_count = 3 where id = ?1")
                        .setParameter(1, delivery.getId())
                        .executeUpdate())
                .isInstanceOf(PersistenceException.class);
    }

    private ReminderDelivery delivery() {
        Event event = persist(lightEvent("delivery-share").build());
        Reminder reminder = persist(new Reminder(event, now, "제목", "본문"));
        Rsvp rsvp = persist(new Rsvp(
                event,
                "참석자",
                Attendance.ATTENDING,
                "guest@example.com",
                com.swyp.invite.rsvp.entity.ReminderStatus.PENDING));
        return new ReminderDelivery(reminder, rsvp, now);
    }
}
