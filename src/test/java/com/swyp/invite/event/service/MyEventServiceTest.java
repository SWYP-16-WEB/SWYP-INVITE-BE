package com.swyp.invite.event.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.dto.MyEventResponse;
import com.swyp.invite.event.dto.MyEventsRequest;
import com.swyp.invite.event.dto.MyEventsResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.ReminderStatus;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class MyEventServiceTest extends EntityTestSupport {
    @Autowired
    private MyEventService service;

    @MockitoBean
    private Clock clock;

    private User host;
    private static final LocalDateTime EVENT_AT = LocalDateTime.of(2027, 1, 16, 18, 30);

    @BeforeEach
    void setUp() {
        host = persist(new User("api09-host", "모임장"));
        now("2027-01-17T12:00:00");
    }

    @Test
    void 본인_모임만_상태별로_정렬하고_완료된_만료_모임도_남긴다() {
        Event past = save("past", EVENT_AT.minusDays(10));
        Event recent = save("recent", EVENT_AT);
        Event near = save("near", EVENT_AT.plusDays(1));
        Event sameTime = save("same-time", EVENT_AT.plusDays(1));
        Event far = save("far", EVENT_AT.plusDays(3));
        save("old", EVENT_AT.minusYears(1));
        User other = persist(new User("other", "다른 호스트"));
        persist(memberEvent(other, "other-event").eventAt(EVENT_AT).build());
        persist(lightEvent("light").eventAt(EVENT_AT).build());
        em.flush();
        em.clear();

        assertThat(ids(list(EventStatus.IN_PROGRESS, 0, 10)))
                .containsExactly(sameTime.getId(), near.getId(), far.getId());
        assertThat(ids(list(EventStatus.DONE, 0, 10))).containsExactly(recent.getId(), past.getId());
        MyEventsResponse all = list(null, 0, 10);
        assertThat(ids(all)).containsExactly(far.getId(), sameTime.getId(), near.getId(), recent.getId(), past.getId());
        assertThat(all.items())
                .extracting(MyEventResponse::status)
                .containsExactly(
                        EventStatus.IN_PROGRESS,
                        EventStatus.IN_PROGRESS,
                        EventStatus.IN_PROGRESS,
                        EventStatus.DONE,
                        EventStatus.DONE);
    }

    @Test
    void 페이지마다_이어지는_목록과_hasNext를_반환한다() {
        Event first = save("first", EVENT_AT.plusDays(1));
        Event second = save("second", EVENT_AT.plusDays(2));
        Event third = save("third", EVENT_AT.plusDays(3));
        em.flush();
        em.clear();
        MyEventsResponse page0 = list(EventStatus.IN_PROGRESS, 0, 2);
        MyEventsResponse page1 = list(EventStatus.IN_PROGRESS, 1, 2);
        MyEventsResponse page2 = list(EventStatus.IN_PROGRESS, 2, 2);
        assertThat(ids(page0)).containsExactly(first.getId(), second.getId());
        assertThat(page0.hasNext()).isTrue();
        assertThat(ids(page1)).containsExactly(third.getId());
        assertThat(page1.hasNext()).isFalse();
        assertThat(page2.items()).isEmpty();
        assertThat(page2.hasNext()).isFalse();
    }

    @Test
    void 목록_개수가_size와_같으면_다음_페이지가_없다() {
        save("first", EVENT_AT.plusDays(1));
        save("second", EVENT_AT.plusDays(2));
        assertThat(list(EventStatus.IN_PROGRESS, 0, 2).hasNext()).isFalse();
    }

    @Test
    void 모임이_없으면_빈_목록이다() {
        MyEventsResponse result = list(null, 0, 10);
        assertThat(result.items()).isEmpty();
        assertThat(result.hasNext()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"2027-01-16T23:59:59,IN_PROGRESS", "2027-01-17T00:00:00,DONE"})
    void KST_행사일_다음_날부터_완료되어_목록과_상세가_일치한다(String time, EventStatus status) {
        Event event = save("midnight", EVENT_AT);
        now(time);
        assertThat(service.getEvent(event.getId(), host.getId()).status()).isEqualTo(status);
        assertThat(ids(list(status, 0, 10))).containsExactly(event.getId());
        EventStatus opposite = status == EventStatus.DONE ? EventStatus.IN_PROGRESS : EventStatus.DONE;
        assertThat(list(opposite, 0, 10).items()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"2028-01-16T18:29:59,true", "2028-01-16T18:30:00,false", "2028-01-16T18:30:01,false"})
    void DB에_남아_있어도_1년_경계를_목록과_상세에_적용한다(String time, boolean visible) {
        Event event = save("retention", EVENT_AT);
        em.flush();
        em.clear();
        now(time);
        assertThat(ids(list(null, 0, 10))).hasSize(visible ? 1 : 0);
        if (visible) {
            assertThat(service.getEvent(event.getId(), host.getId()).eventId()).isEqualTo(event.getId());
        } else {
            expectError(event.getId(), host.getId(), ErrorCode.EVENT_NOT_FOUND);
        }
        assertThat(count("events")).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"2029-02-28T18:29:59,true", "2029-02-28T18:30:00,false"})
    void 윤년_행사도_목록과_상세의_보관_기한이_같다(String time, boolean visible) {
        Event event = save("leap", LocalDateTime.of(2028, 2, 29, 18, 30));
        now(time);
        assertThat(ids(list(null, 0, 10))).hasSize(visible ? 1 : 0);
        if (visible) {
            assertThat(service.getEvent(event.getId(), host.getId()).status()).isEqualTo(EventStatus.DONE);
        } else {
            expectError(event.getId(), host.getId(), ErrorCode.EVENT_NOT_FOUND);
        }
    }

    @ParameterizedTest
    @CsvSource({"2027-01-18T18:29:59.999999999,false", "2027-01-18T18:30:00,true", "2027-01-18T18:30:01,true"})
    void 참가비와_정산_정보는_48시간부터_숨기고_DB_값과_참석_인원은_유지한다(String time, boolean expired) {
        Event event = persist(memberEvent(host, "settlement")
                .eventAt(EVENT_AT)
                .fee(25000)
                .settlementInfo("회비는 당일 현금으로")
                .build());
        persist(new Rsvp(event, "참석자", Attendance.ATTENDING, null, null));
        persist(new Rsvp(event, "불참자", Attendance.DECLINED, null, null));
        em.flush();
        em.clear();
        now(time);
        MyEventDetailResponse result = service.getEvent(event.getId(), host.getId());
        assertThat(result.fee()).isEqualTo(expired ? null : 25000);
        assertThat(result.settlementInfo()).isEqualTo(expired ? null : "회비는 당일 현금으로");
        assertThat(result.attendingCount()).isEqualTo(1);
        assertThat(result.status()).isEqualTo(EventStatus.DONE);
        assertThat(raw("select fee from events where id = ?", event.getId())).isEqualTo(25000);
        assertThat(raw("select settlement_info from events where id = ?", event.getId()))
                .isNotNull()
                .isNotEqualTo("회비는 당일 현금으로");
    }

    @ParameterizedTest
    @CsvSource(
            value = {"1|당일 현금 정산", "9999999|", "|당일 현금 정산", "|"},
            delimiter = '|')
    void 만료_전에는_저장된_참가비와_정산_정보를_독립적으로_조회한다(Integer fee, String settlementInfo) {
        Event event = persist(memberEvent(host, "payment-detail")
                .eventAt(EVENT_AT)
                .fee(fee)
                .settlementInfo(settlementInfo)
                .build());
        em.flush();
        em.clear();

        MyEventDetailResponse result = service.getEvent(event.getId(), host.getId());

        assertThat(result.fee()).isEqualTo(fee);
        assertThat(result.settlementInfo()).isEqualTo(settlementInfo);
    }

    @Test
    void 상세는_선택_필드와_사진_키_및_수정_여부를_반환하고_완료_참석자만_센다() {
        Event event = persist(memberEvent(host, "detail")
                .eventAt(EVENT_AT)
                .eventType(EventType.CUSTOM)
                .eventTypeCustom("독서 모임")
                .photoUrl("https://example.com/photos/a%20b+1.png")
                .rsvpDeadline(EVENT_AT.toLocalDate())
                .build());
        em.createNativeQuery("update events set edited_at = ?1 where id = ?2")
                .setParameter(1, EVENT_AT)
                .setParameter(2, event.getId())
                .executeUpdate();
        persist(new Rsvp(event, "같은 이름", Attendance.ATTENDING, null, ReminderStatus.PENDING));
        persist(new Rsvp(event, "같은 이름", Attendance.ATTENDING, null, ReminderStatus.PENDING));
        persist(new Rsvp(event, "불참", Attendance.DECLINED, null, ReminderStatus.PENDING));
        Event other = save("other", EVENT_AT);
        persist(new Rsvp(other, "다른 행사", Attendance.ATTENDING, null, ReminderStatus.PENDING));
        em.flush();
        em.clear();
        MyEventDetailResponse result = service.getEvent(event.getId(), host.getId());
        assertThat(result.attendingCount()).isEqualTo(2);
        assertThat(result.customEventType()).isEqualTo("독서 모임");
        assertThat(result.photoKey()).isEqualTo("photos/a b+1.png");
        assertThat(result.photoUrl()).isEqualTo("https://example.com/photos/a%20b+1.png");
        assertThat(result.rsvpDeadline()).isEqualTo(EVENT_AT.toLocalDate());
        assertThat(result.edited()).isTrue();
        assertThat(result.eventAt().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
    }

    @Test
    void 진행_중에는_참석_수가_null이고_완료_후_응답이_없으면_0이다() {
        Event event = save("empty-detail", EVENT_AT);
        now("2027-01-16T20:00:00");
        MyEventDetailResponse ongoing = service.getEvent(event.getId(), host.getId());
        assertThat(ongoing.attendingCount()).isNull();
        assertThat(ongoing.photoUrl()).isNull();
        assertThat(ongoing.photoKey()).isNull();
        assertThat(ongoing.customEventType()).isNull();
        now("2027-01-17T00:00:00");
        assertThat(service.getEvent(event.getId(), host.getId()).attendingCount())
                .isZero();
    }

    @Test
    void 정산_정보가_이미_삭제되어도_만료된_참가비는_숨긴다() {
        Event event = persist(memberEvent(host, "cleaned-payment")
                .eventAt(EVENT_AT)
                .fee(25000)
                .build());
        em.flush();
        em.clear();
        now("2027-01-18T18:30:00");

        MyEventDetailResponse result = service.getEvent(event.getId(), host.getId());

        assertThat(result.fee()).isNull();
        assertThat(result.settlementInfo()).isNull();
        assertThat(result.attendingCount()).isZero();
    }

    @Test
    void 다른_회원과_라이트_호스트의_이벤트는_거절한다() {
        Event event = save("owner", EVENT_AT);
        User other = persist(new User("stranger", "다른 회원"));
        Event light = persist(lightEvent("light-detail").eventAt(EVENT_AT).build());
        expectError(event.getId(), other.getId(), ErrorCode.FORBIDDEN);
        expectError(light.getId(), host.getId(), ErrorCode.FORBIDDEN);
    }

    @Test
    void 없는_이벤트는_404다() {
        expectError(Long.MAX_VALUE, host.getId(), ErrorCode.EVENT_NOT_FOUND);
    }

    private Event save(String code, LocalDateTime time) {
        return persist(memberEvent(host, code).eventAt(time).build());
    }

    private MyEventsResponse list(EventStatus status, int page, int size) {
        return service.getEvents(host.getId(), new MyEventsRequest(status, page, size));
    }

    private List<Long> ids(MyEventsResponse response) {
        return response.items().stream().map(MyEventResponse::eventId).toList();
    }

    private void now(String time) {
        given(clock.instant()).willReturn(LocalDateTime.parse(time).toInstant(ZoneOffset.ofHours(9)));
    }

    private void expectError(Long eventId, Long userId, ErrorCode code) {
        assertThatThrownBy(() -> service.getEvent(eventId, userId))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
