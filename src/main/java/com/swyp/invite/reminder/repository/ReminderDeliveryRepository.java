package com.swyp.invite.reminder.repository;

import com.swyp.invite.reminder.entity.DeliveryStatus;
import com.swyp.invite.reminder.entity.ReminderDelivery;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ReminderDeliveryRepository extends JpaRepository<ReminderDelivery, Long> {
    @Query("select d.reminder.event.id from ReminderDelivery d where d.id = :id")
    Optional<Long> findEventId(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from ReminderDelivery d join fetch d.reminder join fetch d.rsvp where d.id = :id")
    Optional<ReminderDelivery> findByIdForUpdate(Long id);

    @Query(
            "select d.id from ReminderDelivery d where d.status = :status and d.nextAttemptAt <= :now order by d.nextAttemptAt, d.id")
    List<Long> findDueIds(DeliveryStatus status, LocalDateTime now, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select d from ReminderDelivery d where d.reminder.id = :reminderId and d.status in (com.swyp.invite.reminder.entity.DeliveryStatus.PENDING, com.swyp.invite.reminder.entity.DeliveryStatus.SENDING)")
    List<ReminderDelivery> findOpenForUpdate(Long reminderId, Pageable pageable);
}
