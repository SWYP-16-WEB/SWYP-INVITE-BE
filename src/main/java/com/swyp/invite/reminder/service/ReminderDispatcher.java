package com.swyp.invite.reminder.service;

import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.reminder.entity.DeliveryFailureCode;
import com.swyp.invite.reminder.entity.DeliveryStatus;
import com.swyp.invite.reminder.repository.ReminderDeliveryRepository;
import com.swyp.invite.reminder.repository.ReminderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;

@Slf4j
@RequiredArgsConstructor
public class ReminderDispatcher {
    private static final PageRequest BATCH = PageRequest.of(0, 100);
    private final ReminderRepository reminders;
    private final ReminderDeliveryRepository deliveries;
    private final ReminderDispatchService dispatch;
    private final ReminderEmailSender sender;
    private final EventTimePolicy timePolicy;

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void runOnce() {
        for (Long id : reminders.findDueIds(timePolicy.now(), BATCH)) {
            safely(id, () -> dispatch.initialize(id));
        }
        for (Long id : deliveries.findDueIds(DeliveryStatus.SENDING, timePolicy.now(), BATCH)) {
            safely(id, () -> dispatch.recover(id));
        }
        for (Long id : deliveries.findDueIds(DeliveryStatus.PENDING, timePolicy.now(), BATCH)) {
            safely(id, () -> dispatch.claim(id).ifPresent(this::send));
        }
    }

    private void send(ReminderDispatchService.ClaimedDelivery attempt) {
        if (!timePolicy.now().isBefore(attempt.eventAt())) {
            dispatch.complete(attempt.deliveryId(), attempt.attemptCount(), null, DeliveryFailureCode.EVENT_STARTED);
            return;
        }
        String messageId;
        try {
            messageId = sender.send(attempt.recipient(), attempt.title(), attempt.message());
        } catch (RuntimeException failure) {
            log.warn(
                    "Reminder send failed: deliveryId={}, attempt={}, errorType={}",
                    attempt.deliveryId(),
                    attempt.attemptCount(),
                    failure.getClass().getSimpleName());
            dispatch.complete(attempt.deliveryId(), attempt.attemptCount(), null, DeliveryFailureCode.SEND_FAILED);
            return;
        }
        dispatch.complete(attempt.deliveryId(), attempt.attemptCount(), messageId, null);
    }

    private void safely(Long id, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException failure) {
            log.warn(
                    "Reminder processing deferred: id={}, errorType={}",
                    id,
                    failure.getClass().getSimpleName());
        }
    }
}
