package com.swyp.invite.event.repository;

import com.swyp.invite.event.entity.Event;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface EventRepository extends JpaRepository<Event, Long> {

    Optional<Event> findByShareCode(String shareCode);

    @Query("select e.photoUrl from Event e where e.hostUser.id = :userId and e.photoUrl is not null")
    List<String> findPhotoUrlsByHostUserId(@Param("userId") Long userId);

    Optional<Event> findByHostCodeHash(String hostCodeHash);

    boolean existsByPhotoUrl(String photoUrl);

    boolean existsByPhotoUrlIsNotNull();

    boolean existsByPhotoUrlEndingWith(String suffix);

    boolean existsByPhotoUrlAndIdNot(String photoUrl, Long id);

    @Query(value = """
            select e.id from events e
            where date_add(e.event_at, interval 1 year) <= :now and e.id > :afterId
            order by e.id
            """, nativeQuery = true)
    List<Long> findRetentionEndedIds(
            @Param("now") LocalDateTime now, @Param("afterId") Long afterId, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.id = :eventId")
    Optional<Event> findByIdForUpdate(@Param("eventId") Long eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from Event e where e.hostCodeHash = :hostCodeHash")
    Optional<Event> findByHostCodeHashForUpdate(@Param("hostCodeHash") String hostCodeHash);

    @Query("""
            select e.id from Event e
            where e.eventAt <= :cutoff
              and (e.settlementInfo is not null or exists (
                select r.id from Rsvp r where r.event = e and r.email is not null))
            order by e.eventAt, e.id
            """)
    List<Long> findExpiredContactCandidateIds(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);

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
