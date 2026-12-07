package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.checklist.dto.ChecklistItemWriteRequest;
import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.user.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ChecklistItemLimitConcurrencyTest {
    @Autowired
    private ChecklistService service;

    @Autowired
    private ChecklistItemRepository items;

    @Autowired
    private EntityManager em;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private Clock clock;

    @Test
    void 남은_한_자리에_동시_추가해도_하나만_성공한다() throws Exception {
        given(clock.instant()).willReturn(Instant.parse("2027-01-16T09:00:00Z"));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        Long[] ids = tx.execute(status -> {
            User host = new User(UUID.randomUUID().toString(), "호스트");
            em.persist(host);
            Event event = Event.builder()
                    .hostUser(host)
                    .shareCode(UUID.randomUUID().toString())
                    .eventType(EventType.BIRTHDAY)
                    .title("모임")
                    .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                    .place("우리 집")
                    .build();
            em.persist(event);
            for (int i = 0; i < 49; i++) {
                em.persist(new ChecklistItem(event, "항목 " + i, null, null));
            }
            return new Long[] {host.getId(), event.getId()};
        });
        var executor = Executors.newFixedThreadPool(4);
        CountDownLatch ready = new CountDownLatch(4);
        CountDownLatch start = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<Boolean>>();
            for (int i = 0; i < 4; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("동시 요청 시작 대기 초과");
                    }
                    try {
                        service.addItem(ids[1], ids[0], new ChecklistItemWriteRequest("추가 항목", null, null));
                        return true;
                    } catch (ApiException e) {
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                        return false;
                    }
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int successes = 0;
            for (Future<Boolean> future : futures) {
                if (future.get(15, TimeUnit.SECONDS)) {
                    successes++;
                }
            }
            assertThat(successes).isEqualTo(1);
            assertThat(items.countByEventId(ids[1])).isEqualTo(50);
        } finally {
            start.countDown();
            executor.shutdownNow();
            if (executor.awaitTermination(5, TimeUnit.SECONDS)) {
                tx.executeWithoutResult(status -> em.remove(em.find(User.class, ids[0])));
            }
        }
    }
}
