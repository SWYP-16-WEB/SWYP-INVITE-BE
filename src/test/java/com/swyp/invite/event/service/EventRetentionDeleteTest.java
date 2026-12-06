package com.swyp.invite.event.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.image.service.S3PhotoDeletionService;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderDelivery;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import({TestcontainersConfiguration.class, EventRetentionDeleteTest.SchedulingTestConfig.class})
class EventRetentionDeleteTest {
    private static final LocalDateTime EVENT_AT = LocalDateTime.of(2027, 1, 10, 23, 30);

    @Autowired
    private EventRepository events;

    @Autowired
    private UserRepository users;

    @Autowired
    private EventRetentionDeleteService deletion;

    @Autowired
    private EventTimePolicy timePolicy;

    @Autowired
    private org.springframework.scheduling.TaskScheduler scheduler;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager em;

    @MockitoBean
    private Clock clock;

    @MockitoBean
    private S3PhotoDeletionService photos;

    private TransactionTemplate tx;
    private EventRetentionDeleteJob job;
    private Long userId;
    private Long memberId;
    private Long lightId;
    private String memberPhoto;
    private String lightPhoto;
    private final java.util.Map<Long, Long> deliveryIds = new java.util.HashMap<>();

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        job = new EventRetentionDeleteJob(events, deletion, photos, timePolicy);
        now(EVENT_AT.plusYears(1));
        tx.executeWithoutResult(status -> {
            User host = users.save(new User(UUID.randomUUID().toString(), "호스트"));
            userId = host.getId();
            Event member = events.save(event().hostUser(host).build());
            Event light = events.save(
                    event().hostCodeHash(UUID.randomUUID().toString()).build());
            memberId = member.getId();
            lightId = light.getId();
            memberPhoto = member.getPhotoUrl();
            lightPhoto = light.getPhotoUrl();
            for (Event event : List.of(member, light)) {
                Rsvp rsvp = new Rsvp(
                        event,
                        "참석자",
                        Attendance.ATTENDING,
                        "guest@example.com",
                        com.swyp.invite.rsvp.entity.ReminderStatus.PENDING);
                em.persist(rsvp);
                em.persist(new ChecklistItem(event, "준비물", null, null));
                Reminder reminder = new Reminder(event, EVENT_AT.minusDays(1), "제목", "내용");
                em.persist(reminder);
                ReminderDelivery delivery = new ReminderDelivery(reminder, rsvp, EVENT_AT.minusDays(1));
                em.persist(delivery);
                deliveryIds.put(event.getId(), delivery.getId());
            }
        });
    }

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(status -> {
            events.findById(lightId).ifPresent(events::delete);
            users.deleteById(userId);
        });
    }

    @Test
    void 일년_정각부터_사진을_TX밖에서_삭제하고_모든_연관_기록을_삭제한다() {
        now(EVENT_AT.plusYears(1).minusNanos(1));
        job.runOnce();
        verifyNoInteractions(photos);
        now(EVENT_AT.plusYears(1));
        doAnswer(invocation -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    assertThat(events.findById(memberId)).isPresent();
                    return null;
                })
                .when(photos)
                .delete(memberPhoto);
        job.runOnce();
        job.runOnce();
        verify(photos).delete(memberPhoto);
        verify(photos).delete(lightPhoto);
        assertThat(events.findById(memberId)).isEmpty();
        assertThat(events.findById(lightId)).isEmpty();
        assertThat(users.findById(userId)).isPresent();
        assertChildren(memberId, 0);
        assertChildren(lightId, 0);
    }

    @Test
    void S3_실패한_이벤트는_모두_유지하고_다음_이벤트는_삭제한다() {
        doThrow(new IllegalStateException("S3 오류")).when(photos).delete(memberPhoto);
        job.runOnce();
        assertThat(events.findById(memberId)).isPresent();
        assertChildren(memberId, 1);
        assertThat(events.findById(lightId)).isEmpty();
    }

    @Test
    void 사진이_없으면_S3_없이_이벤트를_삭제한다() {
        tx.executeWithoutResult(
                status -> em.createNativeQuery("update events set photo_url = null where id in (?1, ?2)")
                        .setParameter(1, memberId)
                        .setParameter(2, lightId)
                        .executeUpdate());
        job.runOnce();
        verifyNoInteractions(photos);
        assertThat(events.findById(memberId)).isEmpty();
        assertThat(events.findById(lightId)).isEmpty();
    }

    @Test
    void 윤일_행사도_다음해_이월_이십팔일_정각에_삭제한다() {
        LocalDateTime leap = LocalDateTime.of(2024, 2, 29, 18, 30);
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set event_at = ?1 where id = ?2")
                .setParameter(1, leap)
                .setParameter(2, memberId)
                .executeUpdate());
        now(leap.plusYears(1).minusSeconds(1));
        job.runOnce();
        assertThat(events.findById(memberId)).isPresent();
        now(leap.plusYears(1));
        job.runOnce();
        assertThat(events.findById(memberId)).isEmpty();
    }

    @Test
    void 중복_사진_URL은_다른_이벤트의_사진을_지우지_않도록_보류한다() {
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set photo_url = ?1 where id = ?2")
                .setParameter(1, memberPhoto)
                .setParameter(2, lightId)
                .executeUpdate());
        job.runOnce();
        verifyNoInteractions(photos);
        assertThat(events.findById(memberId)).isPresent();
        assertThat(events.findById(lightId)).isPresent();
    }

    @Test
    void 준비_뒤_사진_참조가_바뀌면_DB를_삭제하지_않는다() {
        var candidate = deletion.prepare(memberId).orElseThrow();
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set photo_url = null where id = ?1")
                .setParameter(1, memberId)
                .executeUpdate());
        deletion.complete(candidate);
        assertThat(events.findById(memberId)).isPresent();
    }

    @Test
    void 준비_뒤_행사일이_바뀌면_DB를_삭제하지_않는다() {
        var candidate = deletion.prepare(memberId).orElseThrow();
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set event_at = ?1 where id = ?2")
                .setParameter(1, EVENT_AT.plusYears(2))
                .setParameter(2, memberId)
                .executeUpdate());
        deletion.complete(candidate);
        assertThat(events.findById(memberId)).isPresent();
    }

    @Test
    void 사진_삭제_뒤_DB_오류는_이벤트와_연관_행을_롤백하고_다음에_재처리한다() {
        tx.executeWithoutResult(status -> {
            em.createNativeQuery(
                            "create table test_retention_block (event_id bigint, foreign key (event_id) references events(id))")
                    .executeUpdate();
            em.createNativeQuery("insert into test_retention_block values (?1)")
                    .setParameter(1, memberId)
                    .executeUpdate();
        });
        try {
            job.runOnce();
            assertThat(events.findById(memberId)).isPresent();
            assertChildren(memberId, 1);
            verify(photos).delete(memberPhoto);
        } finally {
            tx.executeWithoutResult(status ->
                    em.createNativeQuery("drop table test_retention_block").executeUpdate());
        }
        job.runOnce();
        verify(photos, times(2)).delete(memberPhoto);
        assertThat(events.findById(memberId)).isEmpty();
        assertChildren(memberId, 0);
    }

    @Test
    void 후보가_이미_삭제되었으면_재호출해도_오류가_없다() {
        var candidate = deletion.prepare(memberId).orElseThrow();
        tx.executeWithoutResult(status -> events.deleteById(memberId));
        assertThat(deletion.prepare(memberId)).isEmpty();
        deletion.complete(candidate);
    }

    @Test
    void 앞의_백건이_실패해도_다음_실행에서_뒤의_후보를_처리한다() {
        doThrow(new IllegalStateException("S3 오류")).when(photos).delete(org.mockito.ArgumentMatchers.anyString());
        Long later = tx.execute(status -> {
            User host = users.findById(userId).orElseThrow();
            for (int i = 0; i < 98; i++) {
                events.save(event().hostUser(host).build());
            }
            return events.save(event().hostUser(host).photoUrl(null).build()).getId();
        });
        job.runOnce();
        assertThat(events.findById(later)).isPresent();
        job.runOnce();
        assertThat(events.findById(later)).isEmpty();
        assertThat(events.findById(memberId)).isPresent();
    }

    @Test
    void 삭제와_정리_작업이_대기해도_리마인드용_스케줄러_실행_여유가_있다() throws Exception {
        var blocked = new java.util.concurrent.CountDownLatch(2);
        var release = new java.util.concurrent.CountDownLatch(1);
        var ran = new java.util.concurrent.CountDownLatch(1);
        Runnable hold = () -> {
            blocked.countDown();
            try {
                release.await(10, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        try {
            scheduler.schedule(hold, java.time.Instant.now());
            scheduler.schedule(hold, java.time.Instant.now());
            assertThat(blocked.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            scheduler.schedule(ran::countDown, java.time.Instant.now());
            assertThat(ran.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
        }
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    @org.springframework.scheduling.annotation.EnableScheduling
    static class SchedulingTestConfig {}

    private void assertChildren(Long id, long count) {
        tx.executeWithoutResult(status -> {
            for (String table : List.of("rsvps", "checklist_items", "reminders")) {
                assertThat(((Number) em.createNativeQuery("select count(*) from " + table + " where event_id = ?1")
                                        .setParameter(1, id)
                                        .getSingleResult())
                                .longValue())
                        .isEqualTo(count);
            }
            assertThat(((Number) em.createNativeQuery("select count(*) from reminder_deliveries where id = ?1")
                                    .setParameter(1, deliveryIds.get(id))
                                    .getSingleResult())
                            .longValue())
                    .isEqualTo(count);
        });
    }

    private Event.EventBuilder event() {
        return Event.builder()
                .shareCode(UUID.randomUUID().toString())
                .eventType(EventType.BIRTHDAY)
                .title("행사")
                .place("장소")
                .eventAt(EVENT_AT)
                .photoUrl("https://invite-images.s3.ap-northeast-2.amazonaws.com/invitations/" + UUID.randomUUID()
                        + ".jpg");
    }

    private void now(LocalDateTime value) {
        given(clock.instant()).willReturn(value.atZone(TimeConfig.KST).toInstant());
    }
}
