package com.swyp.invite.event.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.ReminderStatus;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.rsvp.repository.RsvpRepository;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EventExpiryCleanupServiceTest {
    private static final LocalDateTime EVENT_AT = LocalDateTime.of(2027, 1, 10, 23, 30);
    private static final LocalDateTime EXPIRES_AT = EVENT_AT.plusHours(48);

    @Autowired
    private EventRepository events;

    @Autowired
    private UserRepository users;

    @Autowired
    private RsvpRepository rsvps;

    @Autowired
    private EventExpiryCleanupService cleanup;

    @Autowired
    private MyEventService myEvents;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager em;

    @MockitoBean
    private Clock clock;

    private TransactionTemplate tx;
    private Long userId;
    private Long memberId;
    private Long lightId;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        now(EXPIRES_AT);
        tx.executeWithoutResult(status -> {
            User host = users.save(new User(UUID.randomUUID().toString(), "호스트"));
            host.updateProfile("호스트", "host@example.com", "회원 계좌");
            userId = host.getId();
            memberId = events.save(event().hostUser(host).build()).getId();
            lightId = events.save(
                            event().hostCodeHash(UUID.randomUUID().toString()).build())
                    .getId();
            for (Long id : List.of(memberId, lightId)) {
                Event event = events.findById(id).orElseThrow();
                rsvps.save(new Rsvp(event, "참석자", Attendance.ATTENDING, "guest@example.com", ReminderStatus.SENT));
                rsvps.save(new Rsvp(event, "불참자", Attendance.DECLINED, "declined@example.com", ReminderStatus.FAILED));
                rsvps.save(new Rsvp(event, "이메일 없음", Attendance.ATTENDING, null, null));
            }
        });
    }

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(status -> {
            events.deleteById(lightId);
            users.deleteById(userId);
        });
    }

    @Test
    void 정확히_48시간부터_회원과_라이트의_이메일과_이벤트_정산정보만_지운다() {
        long before = myEvents.getEvent(memberId, userId).attendingCount();
        cleanup.cleanup(memberId);
        cleanup.cleanup(lightId);
        tx.executeWithoutResult(status -> {
            for (Long id : List.of(memberId, lightId)) {
                Event event = events.findById(id).orElseThrow();
                assertThat(event.getSettlementInfo()).isNull();
                assertThat(event.getPhotoUrl()).startsWith("https://example.com/invitations/");
                assertThat(event.getFee()).isEqualTo(1000);
                assertThat(event.getEditedAt()).isNull();
                List<Rsvp> responses = rsvps.findAllByEventIdOrderByCreatedAtDescIdDesc(id);
                assertThat(responses).hasSize(3).extracting(Rsvp::getEmail).containsOnlyNulls();
                assertThat(responses).extracting(Rsvp::getName).containsExactlyInAnyOrder("참석자", "불참자", "이메일 없음");
                assertThat(responses)
                        .extracting(Rsvp::getAttendance)
                        .containsExactlyInAnyOrder(Attendance.ATTENDING, Attendance.ATTENDING, Attendance.DECLINED);
                assertThat(responses)
                        .extracting(Rsvp::getReminderStatus)
                        .containsExactlyInAnyOrder(ReminderStatus.SENT, ReminderStatus.FAILED, null);
                assertThat(em.createNativeQuery("select count(*) from rsvps where event_id = ?1 and email is not null")
                                .setParameter(1, id)
                                .getSingleResult())
                        .hasToString("0");
            }
            User user = users.findById(userId).orElseThrow();
            assertThat(user.getSettlementInfo()).isEqualTo("회원 계좌");
            assertThat(user.getEmail()).isEqualTo("host@example.com");
        });
        assertThat(myEvents.getEvent(memberId, userId).attendingCount())
                .isEqualTo(before)
                .isEqualTo(2);
    }

    @Test
    void 만료_직전은_그대로_두고_정각에_정리한다() {
        now(EXPIRES_AT.minusNanos(1));
        cleanup.cleanup(memberId);
        assertThat(hasContact(memberId)).isTrue();
        now(EXPIRES_AT);
        cleanup.cleanup(memberId);
        assertThat(hasContact(memberId)).isFalse();
        assertThat(hasContact(lightId)).isTrue();
    }

    @Test
    void 시간이_지난_뒤_실행해도_정리하고_반복_실행은_안전하다() {
        now(EXPIRES_AT.plusDays(3));
        cleanup.cleanup(memberId);
        cleanup.cleanup(memberId);
        assertThat(hasContact(memberId)).isFalse();
        assertThat(rsvps.countByEventIdAndAttendance(memberId, Attendance.ATTENDING))
                .isEqualTo(2);
    }

    @Test
    void 후보는_만료됐고_정리할_값이_남은_이벤트만_포함한다() {
        assertThat(candidates()).contains(memberId, lightId);
        cleanup.cleanup(memberId);
        assertThat(candidates()).doesNotContain(memberId).contains(lightId);
        now(EXPIRES_AT.minusSeconds(1));
        assertThat(candidates()).doesNotContain(memberId, lightId);
    }

    @Test
    void 정산정보가_없어도_이메일이_남으면_후보로_정리한다() {
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set settlement_info = null where id = ?1")
                .setParameter(1, memberId)
                .executeUpdate());
        assertThat(candidates()).contains(memberId);
        cleanup.cleanup(memberId);
        assertThat(hasContact(memberId)).isFalse();
    }

    @Test
    void 이메일이_없어도_정산정보가_남으면_후보로_정리한다() {
        tx.executeWithoutResult(status -> em.createNativeQuery("update rsvps set email = null where event_id = ?1")
                .setParameter(1, memberId)
                .executeUpdate());
        assertThat(candidates()).contains(memberId);
        cleanup.cleanup(memberId);
        assertThat(hasContact(memberId)).isFalse();
    }

    @Test
    void 삭제된_이벤트_후보는_건너뛴다() {
        tx.executeWithoutResult(status -> events.deleteById(memberId));
        cleanup.cleanup(memberId);
        assertThat(events.findById(memberId)).isEmpty();
    }

    @Test
    void 같은_이벤트를_동시에_정리해도_응답과_인원을_유지한다() throws Exception {
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> cleanup.cleanup(memberId));
            var second = executor.submit(() -> cleanup.cleanup(memberId));
            first.get(10, java.util.concurrent.TimeUnit.SECONDS);
            second.get(10, java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(hasContact(memberId)).isFalse();
        assertThat(rsvps.countByEventIdAndAttendance(memberId, Attendance.ATTENDING))
                .isEqualTo(2);
    }

    @Test
    void 후보_조회_뒤_행사일이_미래로_바뀌면_정리하지_않는다() {
        assertThat(candidates()).contains(memberId);
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set event_at = ?1 where id = ?2")
                .setParameter(1, EXPIRES_AT.plusDays(1))
                .setParameter(2, memberId)
                .executeUpdate());
        cleanup.cleanup(memberId);
        assertThat(hasContact(memberId)).isTrue();
        tx.executeWithoutResult(status -> assertThat(rsvps.findAllByEventIdOrderByCreatedAtDescIdDesc(memberId))
                .extracting(Rsvp::getEmail)
                .contains("guest@example.com", "declined@example.com"));
    }

    @Test
    void 이메일_갱신이_DB에서_실패하면_정산정보도_롤백하고_다음에_재처리한다() {
        Long responseId = tx.execute(status -> rsvps.findAllByEventIdOrderByCreatedAtDescIdDesc(memberId).stream()
                .filter(rsvp -> "참석자".equals(rsvp.getName()))
                .findFirst()
                .orElseThrow()
                .getId());
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("update rsvps set name = 'expiry-failure-target' where id = ?1")
                    .setParameter(1, responseId)
                    .executeUpdate();
            em.createNativeQuery(
                            "alter table rsvps add constraint test_keep_email check (name <> 'expiry-failure-target' or email is not null)")
                    .executeUpdate();
        });
        try {
            assertThatThrownBy(() -> cleanup.cleanup(memberId)).isInstanceOf(RuntimeException.class);
            tx.executeWithoutResult(status -> {
                assertThat(events.findById(memberId).orElseThrow().getSettlementInfo())
                        .isEqualTo("이벤트 계좌");
                assertThat(rsvps.findById(responseId).orElseThrow().getEmail()).isEqualTo("guest@example.com");
            });
            assertThat(candidates()).contains(memberId);
        } finally {
            tx.executeWithoutResult(status -> em.createNativeQuery("alter table rsvps drop check test_keep_email")
                    .executeUpdate());
        }
        cleanup.cleanup(memberId);
        assertThat(hasContact(memberId)).isFalse();
        assertThat(candidates()).doesNotContain(memberId);
    }

    private List<Long> candidates() {
        return events.findExpiredContactCandidateIds(
                LocalDateTime.ofInstant(clock.instant(), TimeConfig.KST).minusHours(48), PageRequest.of(0, 100));
    }

    private boolean hasContact(Long id) {
        return tx.execute(status -> events.findById(id).orElseThrow().getSettlementInfo() != null
                || rsvps.findAllByEventIdOrderByCreatedAtDescIdDesc(id).stream()
                        .anyMatch(rsvp -> rsvp.getEmail() != null));
    }

    private Event.EventBuilder event() {
        return Event.builder()
                .shareCode(UUID.randomUUID().toString())
                .eventType(EventType.BIRTHDAY)
                .title("행사")
                .place("장소")
                .eventAt(EVENT_AT)
                .settlementInfo("이벤트 계좌")
                .photoUrl("https://example.com/invitations/" + UUID.randomUUID() + ".jpg")
                .fee(1000);
    }

    private void now(LocalDateTime time) {
        given(clock.instant()).willReturn(time.atZone(TimeConfig.KST).toInstant());
    }
}
