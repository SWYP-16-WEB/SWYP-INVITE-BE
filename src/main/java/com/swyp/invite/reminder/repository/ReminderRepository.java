package com.swyp.invite.reminder.repository;

import com.swyp.invite.reminder.entity.Reminder;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface ReminderRepository extends JpaRepository<Reminder, Long> {
    Optional<Reminder> findByEventId(Long eventId);

    @Query("select r.event.id from Reminder r where r.id = :id")
    Optional<Long> findEventId(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reminder r where r.id = :id")
    Optional<Reminder> findByIdForUpdate(Long id);

    @Query(
            "select r.id from Reminder r where r.status = com.swyp.invite.reminder.entity.ReminderStatus.PENDING and r.dispatchStartedAt is null and r.remindAt <= :now order by r.remindAt, r.id")
    List<Long> findDueIds(LocalDateTime now, Pageable pageable);
}
