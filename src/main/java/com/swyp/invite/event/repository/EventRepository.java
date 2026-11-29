package com.swyp.invite.event.repository;

import com.swyp.invite.event.entity.Event;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, Long> {

    Optional<Event> findByShareCode(String shareCode);

    @Query(value = """
            SELECT e.* FROM events e
            WHERE e.host_user_id = :userId
              AND DATE_ADD(e.event_at, INTERVAL 1 YEAR) > :now
              AND (:status IS NULL
                   OR (:status = 'IN_PROGRESS' AND e.event_at >= :today)
                   OR (:status = 'DONE' AND e.event_at < :today))
            ORDER BY CASE WHEN :ascending THEN e.event_at END ASC, e.event_at DESC, e.id DESC
            """, nativeQuery = true)
    Slice<Event> findMyEvents(
            @Param("userId") Long userId,
            @Param("now") LocalDateTime now,
            @Param("today") LocalDateTime today,
            @Param("status") String status,
            @Param("ascending") boolean ascending,
            Pageable pageable);
}
