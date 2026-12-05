package com.swyp.invite.reminder.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.reminder.dto.ReminderResponse;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderStatus;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class ReminderServiceTest extends EntityTestSupport {
    private static final String CODE = "23456789ABCDEFGH";
    private static final String HASH = "1f55571d034cc913bf067dcb0b56be2064461dd73f0d11f2a94d57265b6df2f5";

    @Autowired
    private ReminderService service;

    @MockitoBean
    private Clock clock;

    private User host;
    private Event member;
    private Event light;

    @BeforeEach
    void setUp() {
        host = persist(new User("reminder-host", "호스트"));
        member = persist(memberEvent(host, "member-reminder")
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .build());
        light = persist(lightEvent("light-reminder")
                .hostCodeHash(HASH)
                .eventAt(member.getEventAt())
                .build());
        now("2027-01-10T03:00:00Z");
        em.flush();
    }

    @Test
    void 회원과_라이트_모두_예약이_없으면_빈_결과다() {
        assertThat(service.get(member.getId(), host.getId())).isEmpty();
        assertThat(service.getByHostCode(CODE)).isEmpty();
    }

    @Test
    void 회원과_라이트_모두_발송시작후_조회는_허용하고_수정은_차단한다() {
        for (Event event : java.util.List.of(member, light)) {
            Reminder reminder = persist(new Reminder(event, LocalDateTime.of(2027, 1, 10, 11, 0), "제목", "본문"));
            reminder.startDispatch(LocalDateTime.of(2027, 1, 10, 11, 0), 1);
        }
        em.flush();
        assertThat(service.get(member.getId(), host.getId())).isPresent();
        assertThat(service.getByHostCode(CODE)).isPresent();
        assertThatThrownBy(() -> service.put(member.getId(), host.getId(), request("2027-01-15T12:00:00+09:00")))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REMINDER_DISPATCH_STARTED));
        assertThatThrownBy(() -> service.putByHostCode(CODE, request("2027-01-15T12:00:00+09:00")))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REMINDER_DISPATCH_STARTED));
    }

    @Test
    void 회원_최초_저장과_조회는_동일한_설정을_반환한다() {
        ReminderResponse response = service.put(member.getId(), host.getId(), request("2027-01-15T12:00:00+09:00"));
        em.flush();
        em.clear();
        assertThat(service.get(member.getId(), host.getId())).contains(response);
        assertThat(count("reminders")).isEqualTo(1);
        assertThat(response.reminderAt()).isEqualTo(OffsetDateTime.parse("2027-01-15T12:00:00+09:00"));
    }

    @Test
    void 라이트는_정규화한_코드의_해시로_조회하여_저장한다() {
        ReminderResponse response = service.putByHostCode("  " + CODE + "  ", request("2027-01-15T12:00:00+09:00"));
        em.flush();
        em.clear();
        assertThat(service.getByHostCode(CODE)).contains(response);
        Reminder saved =
                em.createQuery("select r from Reminder r", Reminder.class).getSingleResult();
        assertThat(saved.getEvent().getId()).isEqualTo(light.getId());
        assertThat(saved.getStatus()).isEqualTo(ReminderStatus.PENDING);
    }

    @Test
    void 기존_예약은_같은_행을_수정하고_개인별_발송_상태는_보존한다() {
        Reminder reminder = persist(new Reminder(member, LocalDateTime.of(2027, 1, 14, 12, 0), "이전", "이전 내용"));
        Rsvp rsvp = persist(new Rsvp(
                member,
                "참석자",
                Attendance.ATTENDING,
                "guest@example.com",
                com.swyp.invite.rsvp.entity.ReminderStatus.SENT));
        em.flush();
        Long reminderId = reminder.getId();
        service.put(member.getId(), host.getId(), request("2027-01-15T12:00:00+09:00"));
        em.flush();
        em.clear();
        assertThat(count("reminders")).isEqualTo(1);
        Reminder saved = em.find(Reminder.class, reminderId);
        assertThat(saved.getTitle()).isEqualTo("모임 알림");
        assertThat(saved.getStatus()).isEqualTo(ReminderStatus.PENDING);
        assertThat(em.find(Rsvp.class, rsvp.getId()).getReminderStatus())
                .isEqualTo(com.swyp.invite.rsvp.entity.ReminderStatus.SENT);
    }

    @Test
    void 본문_공백과_줄바꿈을_원문대로_저장하고_다른_오프셋은_KST로_변환한다() {
        ReminderWriteRequest input =
                new ReminderWriteRequest(OffsetDateTime.parse("2027-01-15T03:00:00Z"), " 제목 ", " 첫 줄\n둘째 줄 ");
        ReminderResponse response = service.put(member.getId(), host.getId(), input);
        em.flush();
        em.clear();
        assertThat(response.title()).isEqualTo(" 제목 ");
        assertThat(response.message()).isEqualTo(" 첫 줄\n둘째 줄 ");
        assertThat(response.reminderAt().toString()).isEqualTo("2027-01-15T12:00+09:00");
        assertThat(em.createQuery("select r from Reminder r", Reminder.class)
                        .getSingleResult()
                        .getRemindAt())
                .isEqualTo(LocalDateTime.of(2027, 1, 15, 12, 0));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-01-16T09:30:00Z", "2027-01-16T09:30:01Z", "2027-01-18T09:30:00Z"})
    void 행사_시작_이후는_예약이_없어도_회원과_라이트_GET_PUT을_차단한다(String instant) {
        now(instant);
        expect(() -> service.get(member.getId(), host.getId()), ErrorCode.REMINDER_CLOSED);
        expect(() -> service.getByHostCode(CODE), ErrorCode.REMINDER_CLOSED);
        expect(
                () -> service.put(member.getId(), host.getId(), request("2027-01-15T12:00:00+09:00")),
                ErrorCode.REMINDER_CLOSED);
        expect(() -> service.putByHostCode(CODE, request("2027-01-15T12:00:00+09:00")), ErrorCode.REMINDER_CLOSED);
        assertThat(count("reminders")).isZero();
    }

    @Test
    void 시작_직전까지_GET은_허용한다() {
        now("2027-01-16T09:29:59Z");
        assertThat(service.get(member.getId(), host.getId())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "2027-01-10T11:59:59+09:00",
                "2027-01-10T12:00:00+09:00",
                "2027-01-16T18:30:00+09:00",
                "2027-01-16T18:30:01+09:00"
            })
    void 현재시각_이하나_행사시작_이상인_예약은_거절한다(String reminderAt) {
        expect(() -> service.put(member.getId(), host.getId(), request(reminderAt)), ErrorCode.VALIDATION_FAILED);
        assertThat(count("reminders")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-01-10T12:00:01+09:00", "2027-01-16T18:29:59+09:00"})
    void 현재시각_직후와_행사시작_직전의_예약은_가능하다(String reminderAt) {
        assertThat(service.put(member.getId(), host.getId(), request(reminderAt))
                        .reminderAt())
                .isEqualTo(OffsetDateTime.parse(reminderAt));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-01-10T12:00:00.000000001+09:00", "2027-01-16T18:29:59.900+09:00"})
    void DB에서_시각이_달라질_소수초_예약은_저장하지_않는다(String reminderAt) {
        expect(() -> service.put(member.getId(), host.getId(), request(reminderAt)), ErrorCode.VALIDATION_FAILED);
        assertThat(count("reminders")).isZero();
    }

    @Test
    void 발송_완료_예약을_조회할_수_있지만_수정하면_기존값을_보존한다() {
        Reminder sent = persist(new Reminder(light, LocalDateTime.of(2027, 1, 9, 12, 0), "발송 제목", "발송 내용"));
        em.flush();
        em.createNativeQuery("update reminders set status = 'SENT' where id = ?1")
                .setParameter(1, sent.getId())
                .executeUpdate();
        em.clear();
        assertThat(service.getByHostCode(CODE).orElseThrow().title()).isEqualTo("발송 제목");
        expect(
                () -> service.putByHostCode(CODE, request("2027-01-15T12:00:00+09:00")),
                ErrorCode.REMINDER_ALREADY_SENT);
        em.flush();
        em.clear();
        Reminder found = em.find(Reminder.class, sent.getId());
        assertThat(found.getTitle()).isEqualTo("발송 제목");
        assertThat(found.getMessage()).isEqualTo("발송 내용");
        assertThat(found.getStatus()).isEqualTo(ReminderStatus.SENT);
    }

    @Test
    void 타인과_라이트_이벤트를_회원_경로로_변경할_수_없다() {
        expect(
                () -> service.put(member.getId(), host.getId() + 100, request("2027-01-15T12:00:00+09:00")),
                ErrorCode.FORBIDDEN);
        expect(() -> service.get(light.getId(), host.getId()), ErrorCode.FORBIDDEN);
        expect(
                () -> service.put(light.getId(), host.getId(), request("2027-01-15T12:00:00+09:00")),
                ErrorCode.FORBIDDEN);
    }

    private ReminderWriteRequest request(String time) {
        return new ReminderWriteRequest(OffsetDateTime.parse(time), "모임 알림", "내일 만나요");
    }

    private void now(String instant) {
        given(clock.instant()).willReturn(Instant.parse(instant));
    }

    private void expect(Supplier<?> action, ErrorCode code) {
        assertThatThrownBy(action::get)
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
