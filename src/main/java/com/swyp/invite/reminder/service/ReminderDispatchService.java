package com.swyp.invite.reminder.service;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.reminder.entity.DeliveryFailureCode;
import com.swyp.invite.reminder.entity.DeliveryStatus;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderDelivery;
import com.swyp.invite.reminder.entity.ReminderDispatchResult;
import com.swyp.invite.reminder.entity.ReminderStatus;
import com.swyp.invite.reminder.repository.ReminderDeliveryRepository;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.rsvp.repository.RsvpRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReminderDispatchService {
    private final EventRepository events;
    private final ReminderRepository reminders;
    private final ReminderDeliveryRepository deliveries;
    private final RsvpRepository rsvps;
    private final EventTimePolicy timePolicy;

    @Transactional
    public void initialize(Long reminderId) {
        Optional<Event> locked = reminders.findEventId(reminderId).flatMap(events::findByIdForUpdate);
        if (locked.isEmpty()) {
            return;
        }
        Reminder reminder = reminders.findByIdForUpdate(reminderId).orElse(null);
        LocalDateTime now = timePolicy.now();
        if (reminder == null
                || reminder.getStatus() != ReminderStatus.PENDING
                || reminder.getDispatchStartedAt() != null
                || reminder.getRemindAt().isAfter(now)) {
            return;
        }
        if (!now.isBefore(locked.get().getEventAt())) {
            reminder.startDispatch(now.withNano(0), 0);
            reminder.finishDispatch(ReminderDispatchResult.EVENT_STARTED);
            return;
        }
        List<Rsvp> targets = rsvps.findReminderTargets(locked.get().getId(), reminder.getRemindAt());
        reminder.startDispatch(now.withNano(0), targets.size());
        deliveries.saveAll(targets.stream()
                .map(rsvp -> new ReminderDelivery(reminder, rsvp, now.withNano(0)))
                .toList());
        if (targets.isEmpty()) {
            reminder.finishDispatch(ReminderDispatchResult.NO_TARGETS);
        }
    }

    @Transactional
    public Optional<ClaimedDelivery> claim(Long deliveryId) {
        Optional<ReminderDelivery> locked = lockDelivery(deliveryId);
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        ReminderDelivery delivery = locked.get();
        LocalDateTime now = timePolicy.now();
        if (delivery.getStatus() != DeliveryStatus.PENDING
                || delivery.getNextAttemptAt().isAfter(now)) {
            return Optional.empty();
        }
        LocalDateTime eventAt = delivery.getReminder().getEvent().getEventAt();
        if (!now.isBefore(eventAt)) {
            delivery.fail(DeliveryFailureCode.EVENT_STARTED, null);
            finishIfDone(delivery.getReminder());
            return Optional.empty();
        }
        delivery.claim(now.withNano(0), ceilSecond(now.plusMinutes(2)));
        return Optional.of(new ClaimedDelivery(
                deliveryId,
                delivery.getAttemptCount(),
                delivery.getRsvp().getEmail(),
                delivery.getReminder().getTitle(),
                delivery.getReminder().getMessage(),
                eventAt));
    }

    @Transactional
    public void complete(Long deliveryId, int attemptCount, String messageId, DeliveryFailureCode failure) {
        lockDelivery(deliveryId).ifPresent(delivery -> {
            if (delivery.getStatus() != DeliveryStatus.SENDING || delivery.getAttemptCount() != attemptCount) {
                return;
            }
            if (failure == null && messageId != null && !messageId.isBlank()) {
                delivery.succeed(messageId);
            } else {
                failOrRetry(delivery, failure == null ? DeliveryFailureCode.SEND_FAILED : failure);
            }
            finishIfDone(delivery.getReminder());
        });
    }

    @Transactional
    public void recover(Long deliveryId) {
        lockDelivery(deliveryId).ifPresent(delivery -> {
            if (delivery.getStatus() == DeliveryStatus.SENDING
                    && !delivery.getNextAttemptAt().isAfter(timePolicy.now())) {
                failOrRetry(delivery, DeliveryFailureCode.LEASE_EXPIRED);
                finishIfDone(delivery.getReminder());
            }
        });
    }

    private Optional<ReminderDelivery> lockDelivery(Long deliveryId) {
        return deliveries
                .findEventId(deliveryId)
                .flatMap(events::findByIdForUpdate)
                .flatMap(event -> deliveries.findByIdForUpdate(deliveryId));
    }

    private void failOrRetry(ReminderDelivery delivery, DeliveryFailureCode failure) {
        LocalDateTime retryAt = ceilSecond(timePolicy.now().plusMinutes(1));
        boolean retry = delivery.getAttemptCount() < 2
                && failure != DeliveryFailureCode.EVENT_STARTED
                && retryAt.isBefore(delivery.getReminder().getEvent().getEventAt());
        delivery.fail(failure, retry ? retryAt : null);
    }

    private void finishIfDone(Reminder reminder) {
        if (deliveries.findOpenForUpdate(reminder.getId(), PageRequest.of(0, 1)).isEmpty()) {
            reminder.finishDispatch(ReminderDispatchResult.PROCESSED);
        }
    }

    private LocalDateTime ceilSecond(LocalDateTime time) {
        return time.getNano() == 0 ? time : time.plusSeconds(1).withNano(0);
    }

    public record ClaimedDelivery(
            Long deliveryId, int attemptCount, String recipient, String title, String message, LocalDateTime eventAt) {
        @Override
        public String toString() {
            return "ClaimedDelivery[deliveryId=" + deliveryId + ", attemptCount=" + attemptCount + "]";
        }
    }
}
