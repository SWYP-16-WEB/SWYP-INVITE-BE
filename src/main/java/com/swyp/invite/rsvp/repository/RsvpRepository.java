package com.swyp.invite.rsvp.repository;

import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.Rsvp;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RsvpRepository extends JpaRepository<Rsvp, Long> {

    long countByEventIdAndAttendance(Long eventId, Attendance attendance);

    List<Rsvp> findAllByEventIdOrderByCreatedAtDescIdDesc(Long eventId);

    @Modifying(flushAutomatically = true)
    @Query("update Rsvp r set r.email = null where r.event.id = :eventId and r.email is not null")
    int clearEmailsByEventId(@Param("eventId") Long eventId);

    @Lock(LockModeType.PESSIMISTIC_READ)
    @Query(
            "select r from Rsvp r where r.event.id = :eventId and r.attendance = com.swyp.invite.rsvp.entity.Attendance.ATTENDING and r.email is not null and r.createdAt <= :scheduledAt order by r.id")
    List<Rsvp> findReminderTargets(Long eventId, LocalDateTime scheduledAt);
}
