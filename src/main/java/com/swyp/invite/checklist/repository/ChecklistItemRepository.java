package com.swyp.invite.checklist.repository;

import com.swyp.invite.checklist.entity.ChecklistItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, Long> {
    List<ChecklistItem> findAllByEventIdOrderByIdAsc(Long eventId);
}
