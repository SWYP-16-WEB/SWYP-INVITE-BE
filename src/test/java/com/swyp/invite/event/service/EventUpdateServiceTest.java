package com.swyp.invite.event.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.dto.EventUpdateRequest;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.image.service.UploadedPhotoVerifier;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderDispatchResult;
import com.swyp.invite.user.entity.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class EventUpdateServiceTest extends EntityTestSupport {

    private static final LocalDateTime EVENT_AT = LocalDateTime.of(2027, 1, 16, 18, 30);

    private static final LocalDate DEADLINE = LocalDate.of(2027, 1, 14);

    private static final String PHOTO_KEY = "invitations/123e4567-e89b-12d3-a456-426614174000.jpg";

    private static final String NEW_PHOTO_KEY = "invitations/223e4567-e89b-12d3-a456-426614174000.png";

    private static final String BUCKET_URL = "https://test-bucket.s3.ap-northeast-2.amazonaws.com/";

    @Autowired
    private EventService service;

    @MockitoBean
    private Clock clock;

    @MockitoBean
    private UploadedPhotoVerifier photoVerifier;

    private User host;

    private Event event;

    @BeforeEach
    void setUp() {
        now("2027-01-10T12:00:00");
        host = persist(new User("1001", "모임장"));
        event = persist(memberEvent(host, "event123")
                .eventAt(EVENT_AT)
                .rsvpDeadline(DEADLINE)
                .fee(30000)
                .settlementInfo("가짜은행 000-000-000000")
                .photoUrl(BUCKET_URL + PHOTO_KEY)
                .build());
        em.flush();
    }

    @Test
    void 값을_바꾸고_수정한_시각을_남기며_내_모임_상세와_같은_모양으로_돌려준다() {
        MyEventDetailResponse response = service.update(
                event.getId(),
                host.getId(),
                new EventUpdateRequest(
                        "새 제목",
                        at(EVENT_AT),
                        "새 장소",
                        LocalDate.of(2027, 1, 15),
                        new BigDecimal("5000"),
                        "새 정산 정보",
                        PHOTO_KEY));
        em.flush();
        em.clear();

        Event saved = em.find(Event.class, event.getId());
        assertThat(saved.getTitle()).isEqualTo("새 제목");
        assertThat(saved.getPlace()).isEqualTo("새 장소");
        assertThat(saved.getEventAt()).isEqualTo(EVENT_AT);
        assertThat(saved.getRsvpDeadline()).isEqualTo(LocalDate.of(2027, 1, 15));
        assertThat(saved.getFee()).isEqualTo(5000);
        assertThat(saved.getSettlementInfo()).isEqualTo("새 정산 정보");
        assertThat(saved.getPhotoUrl()).isEqualTo(BUCKET_URL + PHOTO_KEY);
        assertThat(saved.getEditedAt()).isEqualTo(LocalDateTime.of(2027, 1, 10, 12, 0));
        assertThat(saved.getShareCode()).isEqualTo("event123");
        assertThat(response.eventId()).isEqualTo(event.getId());
        assertThat(response.title()).isEqualTo("새 제목");
        assertThat(response.eventAt().toLocalDateTime()).isEqualTo(EVENT_AT);
        assertThat(response.photoKey()).isEqualTo(PHOTO_KEY);
        assertThat(response.fee()).isEqualTo(5000);
        assertThat(response.status()).isEqualTo(EventStatus.IN_PROGRESS);
        assertThat(response.edited()).isTrue();
        assertThat(response.attendingCount()).isNull();
        verifyNoInteractions(photoVerifier);
    }

    @Test
    void 보내지_않은_선택_값은_지워진다() {
        service.update(event.getId(), host.getId(), request("생일 파티", EVENT_AT, null, null));
        em.flush();
        em.clear();

        Event saved = em.find(Event.class, event.getId());
        assertThat(saved.getRsvpDeadline()).isNull();
        assertThat(saved.getFee()).isNull();
        assertThat(saved.getSettlementInfo()).isNull();
        assertThat(saved.getPhotoUrl()).isNull();
    }

    @Test
    void 남의_이벤트와_라이트_호스트의_이벤트는_FORBIDDEN이고_없는_이벤트는_EVENT_NOT_FOUND다() {
        User other = persist(new User("1002", "다른 회원"));
        Event light = persist(lightEvent("light123").eventAt(EVENT_AT).build());
        em.flush();

        assertCode(() -> service.update(event.getId(), other.getId(), unchanged()), ErrorCode.FORBIDDEN);
        assertCode(() -> service.update(light.getId(), host.getId(), unchanged()), ErrorCode.FORBIDDEN);
        assertCode(() -> service.update(999_999L, host.getId(), unchanged()), ErrorCode.EVENT_NOT_FOUND);
    }

    @Test
    void 행사_당일_자정_전까지_수정할_수_있고_다음_날_0시부터_EVENT_ENDED다() {
        now("2027-01-16T23:59:59");
        service.update(event.getId(), host.getId(), unchanged());

        now("2027-01-17T00:00:00");
        assertCode(() -> service.update(event.getId(), host.getId(), unchanged()), ErrorCode.EVENT_ENDED);
    }

    @Test
    void 행사가_시작된_뒤에도_바꾸지_않은_지난_일시와_마감일은_그대로_보낼_수_있다() {
        now("2027-01-16T20:00:00");

        service.update(event.getId(), host.getId(), request("제목만 바꿈", EVENT_AT, DEADLINE, PHOTO_KEY));
        em.flush();
        em.clear();

        assertThat(em.find(Event.class, event.getId()).getTitle()).isEqualTo("제목만 바꿈");
    }

    @Test
    void 일시를_지금보다_뒤가_아닌_시각으로_바꾸면_eventAt_오류다() {
        assertField(
                () -> service.update(
                        event.getId(),
                        host.getId(),
                        request("생일 파티", LocalDateTime.of(2027, 1, 10, 12, 0), null, PHOTO_KEY)),
                "eventAt");
    }

    @Test
    void 마감일을_오늘보다_앞선_날로_바꾸면_rsvpDeadline_오류다() {
        assertField(
                () -> service.update(
                        event.getId(), host.getId(), request("생일 파티", EVENT_AT, LocalDate.of(2027, 1, 9), PHOTO_KEY)),
                "rsvpDeadline");
    }

    @Test
    void 일시를_바꾸면_아직_보내지_않은_리마인드를_지운다() {
        persist(new Reminder(event, LocalDateTime.of(2027, 1, 15, 10, 0), "제목", "본문"));
        em.flush();

        service.update(event.getId(), host.getId(), request("생일 파티", EVENT_AT.plusDays(4), DEADLINE, PHOTO_KEY));
        em.flush();

        assertThat(count("reminders")).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 일시를_바꿔도_보냈거나_발송이_시작된_리마인드는_그대로_둔다(boolean sent) {
        Reminder reminder = persist(new Reminder(event, LocalDateTime.of(2027, 1, 9, 10, 0), "제목", "본문"));
        reminder.startDispatch(LocalDateTime.of(2027, 1, 9, 10, 0), 0);
        if (sent) {
            reminder.finishDispatch(ReminderDispatchResult.NO_TARGETS);
        }
        em.flush();

        service.update(event.getId(), host.getId(), request("생일 파티", EVENT_AT.plusDays(4), DEADLINE, PHOTO_KEY));
        em.flush();

        assertThat(count("reminders")).isEqualTo(1);
    }

    @Test
    void 일시를_바꾸지_않으면_리마인드를_그대로_둔다() {
        persist(new Reminder(event, LocalDateTime.of(2027, 1, 15, 10, 0), "제목", "본문"));
        em.flush();

        service.update(event.getId(), host.getId(), request("제목만 바꿈", EVENT_AT, DEADLINE, PHOTO_KEY));
        em.flush();

        assertThat(count("reminders")).isEqualTo(1);
    }

    @Test
    void 일시를_바꿨을_때_새_행사일보다_늦은_마감일은_비우고_늦지_않은_마감일은_둔다() {
        service.update(
                event.getId(),
                host.getId(),
                request("생일 파티", LocalDateTime.of(2027, 1, 12, 18, 30), DEADLINE, PHOTO_KEY));
        em.flush();
        em.clear();
        assertThat(em.find(Event.class, event.getId()).getRsvpDeadline()).isNull();

        service.update(
                event.getId(),
                host.getId(),
                request("생일 파티", LocalDateTime.of(2027, 1, 20, 18, 30), LocalDate.of(2027, 1, 20), PHOTO_KEY));
        em.flush();
        em.clear();
        assertThat(em.find(Event.class, event.getId()).getRsvpDeadline()).isEqualTo(LocalDate.of(2027, 1, 20));
    }

    @Test
    void 다른_사진_키를_보내면_확인한_뒤_그_사진으로_바꾼다() {
        given(photoVerifier.verify(NEW_PHOTO_KEY)).willReturn(BUCKET_URL + NEW_PHOTO_KEY);

        MyEventDetailResponse response =
                service.update(event.getId(), host.getId(), request("생일 파티", EVENT_AT, DEADLINE, NEW_PHOTO_KEY));
        em.flush();
        em.clear();

        assertThat(em.find(Event.class, event.getId()).getPhotoUrl()).isEqualTo(BUCKET_URL + NEW_PHOTO_KEY);
        assertThat(response.photoKey()).isEqualTo(NEW_PHOTO_KEY);
    }

    @Test
    void 다른_이벤트에_붙은_사진_키로_바꾸면_photoKey_오류다() {
        persist(memberEvent(host, "other123")
                .eventAt(EVENT_AT)
                .photoUrl(BUCKET_URL + NEW_PHOTO_KEY)
                .build());
        em.flush();
        given(photoVerifier.verify(NEW_PHOTO_KEY)).willReturn(BUCKET_URL + NEW_PHOTO_KEY);

        assertField(
                () -> service.update(event.getId(), host.getId(), request("생일 파티", EVENT_AT, DEADLINE, NEW_PHOTO_KEY)),
                "photoKey");
    }

    private EventUpdateRequest unchanged() {
        return request("생일 파티", EVENT_AT, DEADLINE, PHOTO_KEY);
    }

    private EventUpdateRequest request(String title, LocalDateTime eventAt, LocalDate deadline, String photoKey) {
        return new EventUpdateRequest(title, at(eventAt), "우리 집", deadline, null, null, photoKey);
    }

    private java.time.OffsetDateTime at(LocalDateTime time) {
        return time.atZone(TimeConfig.KST).toOffsetDateTime();
    }

    private void now(String kstTime) {
        given(clock.instant())
                .willReturn(LocalDateTime.parse(kstTime).atZone(TimeConfig.KST).toInstant());
    }

    private void assertCode(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private void assertField(Runnable action, String field) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
            assertThat(e.getField()).isEqualTo(field);
        });
    }
}
