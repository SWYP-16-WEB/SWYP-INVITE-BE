package com.swyp.invite.reminder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.entity.DeliveryStatus;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderDelivery;
import com.swyp.invite.reminder.entity.ReminderDispatchResult;
import com.swyp.invite.reminder.entity.ReminderStatus;
import com.swyp.invite.reminder.repository.ReminderDeliveryRepository;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.rsvp.repository.RsvpRepository;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
@Import(TestcontainersConfiguration.class)
class ReminderDispatcherTest {
    private static final LocalDateTime DUE = LocalDateTime.of(2027, 1, 10, 12, 0);

    @Autowired
    private EventRepository events;

    @Autowired
    private UserRepository users;

    @Autowired
    private RsvpRepository rsvps;

    @Autowired
    private ReminderRepository reminders;

    @Autowired
    private ReminderDeliveryRepository deliveries;

    @Autowired
    private ReminderDispatchService dispatch;

    @Autowired
    private ReminderService settings;

    @Autowired
    private EventTimePolicy timePolicy;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private EntityManager em;

    @MockitoBean
    private ReminderEmailSender sender;

    @MockitoBean
    private Clock clock;

    private TransactionTemplate tx;
    private ReminderDispatcher worker;
    private Long eventId;
    private Long reminderId;
    private Long userId;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        worker = new ReminderDispatcher(reminders, deliveries, dispatch, sender, timePolicy);
        now(DUE);
        tx.executeWithoutResult(status -> {
            User host = users.save(new User(UUID.randomUUID().toString(), "호스트"));
            userId = host.getId();
            Event event = events.save(Event.builder()
                    .hostUser(host)
                    .shareCode(UUID.randomUUID().toString())
                    .eventType(EventType.BIRTHDAY)
                    .title("모임")
                    .place("우리 집")
                    .eventAt(DUE.plusDays(1))
                    .build());
            eventId = event.getId();
            reminderId = reminders
                    .save(new Reminder(event, DUE, " 원문 제목 ", " 첫 줄\n둘째 줄 "))
                    .getId();
        });
        given(sender.send(anyString(), anyString(), anyString())).willReturn("ses-id");
    }

    @AfterEach
    void cleanUp() {
        tx.executeWithoutResult(status -> {
            if (eventId != null) {
                events.deleteById(eventId);
                events.flush();
            }
            if (userId != null) {
                users.deleteById(userId);
            }
        });
    }

    @Test
    void 예약_시각에_참석과_이메일_조건을_만족한_대상만_원문으로_한번_보낸다() {
        Long target = respond(Attendance.ATTENDING, "guest@example.com", DUE.minusSeconds(1));
        respond(Attendance.DECLINED, "declined@example.com", DUE.minusSeconds(1));
        respond(Attendance.ATTENDING, null, DUE.minusSeconds(1));
        respond(Attendance.ATTENDING, "late@example.com", DUE.plusSeconds(1));
        given(sender.send(anyString(), anyString(), anyString())).willAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            return "ses-id";
        });
        now(DUE.minusSeconds(1));
        worker.runOnce();
        verifyNoInteractions(sender);
        now(DUE.plusSeconds(5));
        worker.runOnce();
        worker.runOnce();
        verify(sender).send("guest@example.com", " 원문 제목 ", " 첫 줄\n둘째 줄 ");
        tx.executeWithoutResult(status -> {
            ReminderDelivery delivery = onlyDelivery();
            assertThat(delivery.getRsvp().getId()).isEqualTo(target);
            assertThat(delivery.getStatus()).isEqualTo(DeliveryStatus.SENT);
            assertThat(delivery.getAttemptCount()).isEqualTo(1);
            assertThat(delivery.getSesMessageId()).isEqualTo("ses-id");
            assertThat(rsvps.findById(target).orElseThrow().getReminderStatus())
                    .isEqualTo(com.swyp.invite.rsvp.entity.ReminderStatus.SENT);
            assertFinished(ReminderDispatchResult.PROCESSED, 1);
        });
    }

    @Test
    void 대상이_없으면_종료하고_나중에_참석자가_생겨도_보내지_않는다() {
        worker.runOnce();
        respond(Attendance.ATTENDING, "late@example.com", DUE.plusSeconds(1));
        now(DUE.plusMinutes(1));
        worker.runOnce();
        verifyNoInteractions(sender);
        tx.executeWithoutResult(status -> {
            assertThat(deliveries.findAll()).isEmpty();
            assertFinished(ReminderDispatchResult.NO_TARGETS, 0);
        });
    }

    @Test
    void 첫_실패후_1분부터_한번_재시도하고_성공하면_더_보내지_않는다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        given(sender.send(anyString(), anyString(), anyString()))
                .willThrow(new IllegalStateException("일시 오류"))
                .willReturn("retry-id");
        worker.runOnce();
        tx.executeWithoutResult(status -> {
            assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.PENDING);
            assertThat(onlyDelivery().getAttemptCount()).isEqualTo(1);
            assertThat(onlyDelivery().getNextAttemptAt()).isEqualTo(DUE.plusMinutes(1));
            assertThat(reminders.findById(reminderId).orElseThrow().getStatus()).isEqualTo(ReminderStatus.PENDING);
        });
        now(DUE.plusSeconds(59));
        worker.runOnce();
        verify(sender).send(anyString(), anyString(), anyString());
        now(DUE.plusMinutes(1));
        worker.runOnce();
        worker.runOnce();
        verify(sender, times(2)).send(anyString(), anyString(), anyString());
        tx.executeWithoutResult(status -> {
            assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.SENT);
            assertThat(onlyDelivery().getAttemptCount()).isEqualTo(2);
            assertThat(onlyDelivery().getSesMessageId()).isEqualTo("retry-id");
            assertFinished(ReminderDispatchResult.PROCESSED, 1);
        });
    }

    @Test
    void 재시도까지_실패하면_개별_FAILED를_유지하고_예약은_종료한다() {
        Long target = respond(Attendance.ATTENDING, "guest@example.com", DUE);
        given(sender.send(anyString(), anyString(), anyString())).willThrow(new IllegalStateException("오류"));
        worker.runOnce();
        now(DUE.plusMinutes(1));
        worker.runOnce();
        now(DUE.plusMinutes(10));
        worker.runOnce();
        verify(sender, times(2)).send(anyString(), anyString(), anyString());
        tx.executeWithoutResult(status -> {
            assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(onlyDelivery().getAttemptCount()).isEqualTo(2);
            assertThat(rsvps.findById(target).orElseThrow().getReminderStatus())
                    .isEqualTo(com.swyp.invite.rsvp.entity.ReminderStatus.FAILED);
            assertFinished(ReminderDispatchResult.PROCESSED, 1);
        });
    }

    @Test
    void 일부_실패_재시도_중에는_수정을_차단하고_최종_결과를_각각_보존한다() {
        respond(Attendance.ATTENDING, "ok@example.com", DUE);
        respond(Attendance.ATTENDING, "fail@example.com", DUE);
        given(sender.send(org.mockito.ArgumentMatchers.eq("fail@example.com"), anyString(), anyString()))
                .willThrow(new IllegalStateException("오류"));
        worker.runOnce();
        assertThatThrownBy(() -> settings.put(
                        eventId,
                        userId,
                        new ReminderWriteRequest(
                                OffsetDateTime.of(DUE.plusHours(2), java.time.ZoneOffset.ofHours(9)), "변경", "변경")))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REMINDER_DISPATCH_STARTED));
        now(DUE.plusMinutes(1));
        worker.runOnce();
        tx.executeWithoutResult(status -> {
            assertThat(deliveries.findAll().stream().map(ReminderDelivery::getStatus))
                    .containsExactlyInAnyOrder(DeliveryStatus.SENT, DeliveryStatus.FAILED);
            assertFinished(ReminderDispatchResult.PROCESSED, 2);
        });
    }

    @Test
    void 행사_시작부터는_최초_발송도_재시도도_하지_않는다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set event_at = ?1 where id = ?2")
                .setParameter(1, DUE.plusSeconds(90))
                .setParameter(2, eventId)
                .executeUpdate());
        given(sender.send(anyString(), anyString(), anyString())).willThrow(new IllegalStateException("오류"));
        worker.runOnce();
        now(DUE.plusSeconds(90));
        worker.runOnce();
        verify(sender).send(anyString(), anyString(), anyString());
        tx.executeWithoutResult(status -> {
            assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(onlyDelivery().getAttemptCount()).isEqualTo(1);
            assertFinished(ReminderDispatchResult.PROCESSED, 1);
        });
    }

    @Test
    void 늦게_실행하여_이미_행사가_시작됐으면_발송없이_종료한다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        now(DUE.plusDays(1));
        worker.runOnce();
        verifyNoInteractions(sender);
        tx.executeWithoutResult(status -> assertFinished(ReminderDispatchResult.EVENT_STARTED, 0));
    }

    @Test
    void 중단된_시도를_회수하고_늦은_이전_시도의_결과는_무시한다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        dispatch.initialize(reminderId);
        Long id = tx.execute(status -> onlyDelivery().getId());
        var first = dispatch.claim(id).orElseThrow();
        now(DUE.plusMinutes(2));
        worker.runOnce();
        dispatch.complete(id, first.attemptCount(), "old-id", null);
        tx.executeWithoutResult(status -> assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.PENDING));
        now(DUE.plusMinutes(3));
        worker.runOnce();
        verify(sender).send(anyString(), anyString(), anyString());
        dispatch.complete(id, first.attemptCount(), "old-id", null);
        tx.executeWithoutResult(status -> {
            assertThat(onlyDelivery().getAttemptCount()).isEqualTo(2);
            assertThat(onlyDelivery().getSesMessageId()).isEqualTo("ses-id");
        });
    }

    @Test
    void 중단된_두번째_시도는_추가_발송없이_실패로_종료한다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        dispatch.initialize(reminderId);
        Long id = tx.execute(status -> onlyDelivery().getId());
        dispatch.claim(id);
        now(DUE.plusMinutes(2));
        dispatch.recover(id);
        now(DUE.plusMinutes(3));
        dispatch.claim(id);
        now(DUE.plusMinutes(5));
        worker.runOnce();
        verifyNoInteractions(sender);
        tx.executeWithoutResult(status -> {
            assertThat(onlyDelivery().getAttemptCount()).isEqualTo(2);
            assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.FAILED);
            assertFinished(ReminderDispatchResult.PROCESSED, 1);
        });
    }

    @Test
    void 동시에_작업해도_발송_대상과_실제_요청이_중복되지_않는다() throws Exception {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        CountDownLatch sending = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        given(sender.send(anyString(), anyString(), anyString())).willAnswer(invocation -> {
            sending.countDown();
            if (!finish.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("대기 실패");
            }
            return "ses-id";
        });
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(worker::runOnce);
            try {
                assertThat(sending.await(10, TimeUnit.SECONDS)).isTrue();
                executor.submit(worker::runOnce).get(10, TimeUnit.SECONDS);
            } finally {
                finish.countDown();
            }
            first.get(10, TimeUnit.SECONDS);
        }
        verify(sender).send(anyString(), anyString(), anyString());
        tx.executeWithoutResult(status -> assertThat(deliveries.count()).isEqualTo(1));
    }

    @Test
    void SES_접수_ID가_비어있으면_성공으로_기록하지_않고_재시도한다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        given(sender.send(anyString(), anyString(), anyString()))
                .willReturn(" ")
                .willReturn("accepted");
        worker.runOnce();
        tx.executeWithoutResult(status -> assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.PENDING));
        now(DUE.plusMinutes(1));
        worker.runOnce();
        tx.executeWithoutResult(
                status -> assertThat(onlyDelivery().getSesMessageId()).isEqualTo("accepted"));
    }

    @Test
    void 초미만_실패시각도_최소_1분을_보장하도록_재시도시각을_올림한다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        given(sender.send(anyString(), anyString(), anyString())).willThrow(new IllegalStateException("오류"));
        now(DUE.plusNanos(500_000_000));
        worker.runOnce();
        tx.executeWithoutResult(status -> assertThat(onlyDelivery().getNextAttemptAt())
                .isEqualTo(DUE.plusMinutes(1).plusSeconds(1)));
        now(DUE.plusMinutes(1));
        worker.runOnce();
        verify(sender).send(anyString(), anyString(), anyString());
    }

    @Test
    void 재시도_가능시각이_행사시작과_같으면_예약하지_않고_종료한다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        tx.executeWithoutResult(status -> em.createNativeQuery("update events set event_at = ?1 where id = ?2")
                .setParameter(1, DUE.plusMinutes(1))
                .setParameter(2, eventId)
                .executeUpdate());
        given(sender.send(anyString(), anyString(), anyString())).willThrow(new IllegalStateException("오류"));
        worker.runOnce();
        tx.executeWithoutResult(status -> {
            assertThat(onlyDelivery().getStatus()).isEqualTo(DeliveryStatus.FAILED);
            assertThat(onlyDelivery().getAttemptCount()).isEqualTo(1);
            assertFinished(ReminderDispatchResult.PROCESSED, 1);
        });
    }

    @Test
    void 초기화_전에_취소된_예약은_오래된_후보_ID로_시작하지_않는다() {
        respond(Attendance.ATTENDING, "guest@example.com", DUE);
        tx.executeWithoutResult(status -> reminders.deleteById(reminderId));
        dispatch.initialize(reminderId);
        worker.runOnce();
        verifyNoInteractions(sender);
        assertThat(deliveries.count()).isZero();
    }

    private Long respond(Attendance attendance, String email, LocalDateTime createdAt) {
        return tx.execute(status -> {
            Rsvp rsvp = rsvps.saveAndFlush(new Rsvp(
                    events.findById(eventId).orElseThrow(),
                    "응답자",
                    attendance,
                    email,
                    email == null ? null : com.swyp.invite.rsvp.entity.ReminderStatus.PENDING));
            em.createNativeQuery("update rsvps set created_at = ?1 where id = ?2")
                    .setParameter(1, createdAt)
                    .setParameter(2, rsvp.getId())
                    .executeUpdate();
            return rsvp.getId();
        });
    }

    private ReminderDelivery onlyDelivery() {
        List<ReminderDelivery> all = deliveries.findAll();
        assertThat(all).hasSize(1);
        return all.getFirst();
    }

    private void assertFinished(ReminderDispatchResult result, int count) {
        Reminder reminder = reminders.findById(reminderId).orElseThrow();
        assertThat(reminder.getStatus()).isEqualTo(ReminderStatus.SENT);
        assertThat(reminder.getDispatchResult()).isEqualTo(result);
        assertThat(reminder.getTargetCount()).isEqualTo(count);
        assertThat(reminder.getDispatchStartedAt()).isNotNull();
    }

    private void now(LocalDateTime now) {
        Instant instant = now.atZone(TimeConfig.KST).toInstant();
        given(clock.instant()).willReturn(instant);
    }
}
