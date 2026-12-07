package com.swyp.invite.checklist.repository;

import com.swyp.invite.checklist.entity.ChecklistItem;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, Long> {
    long countByEventId(Long eventId);

    Optional<ChecklistItem> findByIdAndEventId(Long id, Long eventId);

    List<ChecklistItem> findAllByEventIdOrderByIdAsc(Long eventId);
}
