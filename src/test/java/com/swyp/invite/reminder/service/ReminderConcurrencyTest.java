package com.swyp.invite.reminder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.reminder.dto.ReminderResponse;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReminderConcurrencyTest {
    private static final String CODE = "23456789ABCDEFGH";
    private static final String HASH = "1f55571d034cc913bf067dcb0b56be2064461dd73f0d11f2a94d57265b6df2f5";

    @Autowired
    private ReminderService service;

    @Autowired
    private EventRepository events;

    @Autowired
    private ReminderRepository reminders;

    @Autowired
    private UserRepository users;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private Clock clock;

    private TransactionTemplate transaction;
    private Long eventId;
    private Long userId;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T03:00:00Z"));
    }

    @AfterEach
    void cleanUp() {
        transaction.executeWithoutResult(status -> {
            if (eventId != null) {
                events.deleteById(eventId);
                events.flush();
            }
            if (userId != null) {
                users.deleteById(userId);
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 동시_최초_PUT이_모두_성공하고_설정_한_행을_유지한다(boolean light) throws Exception {
        transaction.executeWithoutResult(status -> {
            Event.EventBuilder builder = Event.builder()
                    .shareCode(UUID.randomUUID().toString())
                    .eventType(EventType.BIRTHDAY)
                    .title("동시 저장")
                    .place("우리 집")
                    .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30));
            if (light) {
                builder.hostCodeHash(HASH);
            } else {
                User host = users.save(new User(UUID.randomUUID().toString(), "호스트"));
                userId = host.getId();
                builder.hostUser(host);
            }
            eventId = events.saveAndFlush(builder.build()).getId();
        });
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ReminderWriteRequest first =
                new ReminderWriteRequest(OffsetDateTime.parse("2027-01-15T12:00:00+09:00"), "첫 제목", "첫 본문");
        ReminderWriteRequest second =
                new ReminderWriteRequest(OffsetDateTime.parse("2027-01-15T13:00:00+09:00"), "둘째 제목", "둘째 본문");
        try (var executor = Executors.newFixedThreadPool(2)) {
            var a = executor.submit(() -> put(light, first, ready, start));
            var b = executor.submit(() -> put(light, second, ready, start));
            try {
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            } finally {
                start.countDown();
            }
            assertThat(a.get(15, TimeUnit.SECONDS).title()).isEqualTo("첫 제목");
            assertThat(b.get(15, TimeUnit.SECONDS).title()).isEqualTo("둘째 제목");
        }
        transaction.executeWithoutResult(status -> {
            assertThat(reminders.count()).isEqualTo(1);
            Reminder saved = reminders.findByEventId(eventId).orElseThrow();
            assertThat(ReminderResponse.from(saved))
                    .isIn(
                            new ReminderResponse(first.reminderAt(), first.title(), first.message()),
                            new ReminderResponse(second.reminderAt(), second.title(), second.message()));
        });
    }

    private ReminderResponse put(
            boolean light, ReminderWriteRequest request, CountDownLatch ready, CountDownLatch start)
            throws InterruptedException {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new IllegalStateException("동시 요청 시작을 기다리지 못했습니다");
        }
        return light ? service.putByHostCode(CODE, request) : service.put(eventId, userId, request);
    }
}
