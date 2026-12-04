package com.swyp.invite.reminder.repository;

import com.swyp.invite.reminder.entity.Reminder;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReminderRepository extends JpaRepository<Reminder, Long> {
    Optional<Reminder> findByEventId(Long eventId);
}
