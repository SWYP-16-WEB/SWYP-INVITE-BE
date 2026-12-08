package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.user.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EventChecklistGenerationConcurrencyTest {

    private static final List<String> ITEMS =
            IntStream.rangeClosed(1, 8).mapToObj(i -> "준비물 " + i).toList();

    @Autowired
    private EventChecklistGenerationService service;

    @Autowired
    private ChecklistItemRepository items;

    @Autowired
    private EntityManager em;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private ChecklistGenerator generator;

    @MockitoBean
    private Clock clock;

    @Test
    void 둘이_동시에_AI까지_불러도_여덟_개만_저장하고_한_번만_만든_것으로_적는다() throws Exception {
        given(clock.instant()).willReturn(Instant.parse("2027-01-16T00:00:00Z"));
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
            return new Long[] {host.getId(), event.getId()};
        });
        CountDownLatch bothInside = new CountDownLatch(2);
        given(generator.generate(any(), any(), any(), any(), any())).willAnswer(invocation -> {
            bothInside.countDown();
            if (!bothInside.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("두 요청이 함께 AI 호출에 들어오지 않음");
            }
            return ITEMS;
        });
        var executor = Executors.newFixedThreadPool(2);
        try {
            var futures = new ArrayList<Future<EventChecklistGenerationService.Saved>>();
            for (int i = 0; i < 2; i++) {
                futures.add(executor.submit(() -> service.generateForEvent(ids[1], ids[0])));
            }
            var results = new ArrayList<EventChecklistGenerationService.Saved>();
            for (Future<EventChecklistGenerationService.Saved> future : futures) {
                results.add(future.get(20, TimeUnit.SECONDS));
            }

            assertThat(results)
                    .extracting(EventChecklistGenerationService.Saved::created)
                    .containsExactlyInAnyOrder(true, false);
            assertThat(results)
                    .allSatisfy(saved -> assertThat(saved.checklist().items())
                            .extracting(ChecklistItemResponse::content)
                            .containsExactlyElementsOf(ITEMS));
            assertThat(results.get(0).checklist().items())
                    .extracting(ChecklistItemResponse::itemId)
                    .containsExactlyElementsOf(results.get(1).checklist().items().stream()
                            .map(ChecklistItemResponse::itemId)
                            .toList());
            assertThat(items.countByEventId(ids[1])).isEqualTo(8);
            Object count = tx.execute(
                    status -> em.createNativeQuery("select checklist_generation_count from events where id = ?1")
                            .setParameter(1, ids[1])
                            .getSingleResult());
            assertThat(String.valueOf(count)).isEqualTo("1");
            verify(generator, times(2)).generate(any(), any(), any(), any(), any());
        } finally {
            executor.shutdownNow();
            if (executor.awaitTermination(5, TimeUnit.SECONDS)) {
                tx.executeWithoutResult(status -> em.remove(em.find(User.class, ids[0])));
            }
        }
    }
}
