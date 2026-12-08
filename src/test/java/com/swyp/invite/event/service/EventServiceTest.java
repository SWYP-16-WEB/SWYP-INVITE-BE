package com.swyp.invite.event.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.event.dto.EventChecklistItemRequest;
import com.swyp.invite.event.dto.EventCreateRequest;
import com.swyp.invite.event.dto.EventCreateResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeVerifier;
import com.swyp.invite.image.service.UploadedPhotoVerifier;
import com.swyp.invite.reminder.dto.ReminderWriteRequest;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.user.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

class EventServiceTest extends EntityTestSupport {

    private static final OffsetDateTime EVENT_AT = OffsetDateTime.parse("2027-01-16T18:30:00+09:00");

    private static final String PHOTO_KEY = "invitations/123e4567-e89b-12d3-a456-426614174000.jpg";

    private static final String PHOTO_URL = "https://test-bucket.s3.ap-northeast-2.amazonaws.com/" + PHOTO_KEY;

    @Autowired
    private EventService service;

    @MockitoBean
    private UploadedPhotoVerifier photoVerifier;

    @Test
    void 로그인하지_않으면_라이트_호스트의_이벤트를_만들고_관리_코드를_준다() {
        EventCreateResponse response = service.create(null, request(EventType.BIRTHDAY, null, EVENT_AT, null, null));
        em.flush();
        em.clear();

        Event event = em.find(Event.class, response.eventId());
        assertThat(response.hostCode()).matches("[2-9A-HJ-NP-Z]{16}");
        assertThat(response.shareCode()).matches("[a-z0-9]{20}");
        assertThat(event.getHostUser()).isNull();
        assertThat(event.getHostCodeHash()).isEqualTo(new HostCodeVerifier().hash(response.hostCode()));
        assertThat(event.getShareCode()).isEqualTo(response.shareCode());
        assertThat(event.getEventType()).isEqualTo(EventType.BIRTHDAY);
        assertThat(event.getEventTypeCustom()).isNull();
        assertThat(event.getTitle()).isEqualTo("생일 파티");
        assertThat(event.getEventAt()).isEqualTo(LocalDateTime.of(2027, 1, 16, 18, 30));
        assertThat(event.getPlace()).isEqualTo("우리 집");
        assertThat(event.getRsvpDeadline()).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(event.getFee()).isEqualTo(30000);
        assertThat(event.getSettlementInfo()).isEqualTo("가짜은행 000-000-000000");
        assertThat(event.getPhotoUrl()).isNull();
    }

    @Test
    void 사진_키를_확인해_사진_주소를_저장한다() {
        given(photoVerifier.verify(PHOTO_KEY)).willReturn(PHOTO_URL);

        EventCreateResponse response = service.create(null, withPhoto(PHOTO_KEY));
        em.flush();
        em.clear();

        assertThat(em.find(Event.class, response.eventId()).getPhotoUrl()).isEqualTo(PHOTO_URL);
    }

    @Test
    void 사진_키가_없으면_확인하지_않고_사진_없이_만든다() {
        EventCreateResponse response = service.create(null, withPhoto(null));
        em.flush();
        em.clear();

        assertThat(em.find(Event.class, response.eventId()).getPhotoUrl()).isNull();
        verifyNoInteractions(photoVerifier);
    }

    @Test
    void 이미_다른_이벤트에_붙은_사진이면_photoKey_오류이고_이벤트를_만들지_않는다() {
        persist(lightEvent("share-1").photoUrl(PHOTO_URL).build());
        em.flush();
        given(photoVerifier.verify(PHOTO_KEY)).willReturn(PHOTO_URL);

        assertThatThrownBy(() -> service.create(null, withPhoto(PHOTO_KEY)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(e.getField()).isEqualTo("photoKey");
                });
        assertThat(count("events")).isEqualTo(1);
    }

    @Test
    void 참가비가_없으면_비워_저장한다() {
        EventCreateResponse response = service.create(
                null,
                new EventCreateRequest(
                        EventType.BIRTHDAY, null, "생일 파티", EVENT_AT, "우리 집", null, null, null, null, null, null));
        em.flush();
        em.clear();

        assertThat(em.find(Event.class, response.eventId()).getFee()).isNull();
    }

    @Test
    void 로그인한_회원이_만들면_그_회원의_이벤트가_되고_관리_코드는_없다() {
        User host = persist(new User("1001", "모임장"));

        EventCreateResponse response =
                service.create(host.getId(), request(EventType.CUSTOM, "독서 모임", EVENT_AT, null, null));
        em.flush();
        em.clear();

        Event event = em.find(Event.class, response.eventId());
        assertThat(response.hostCode()).isNull();
        assertThat(event.getHostUser().getId()).isEqualTo(host.getId());
        assertThat(event.getHostCodeHash()).isNull();
        assertThat(event.getEventTypeCustom()).isEqualTo("독서 모임");
    }

    @Test
    void 회원의_체크리스트를_완료_여부와_함께_저장한다() {
        User host = persist(new User("1001", "모임장"));
        List<EventChecklistItemRequest> items = List.of(
                new EventChecklistItemRequest("케이크", "초는 따로 사기", "https://example.com/cake", true),
                new EventChecklistItemRequest("풍선", null, null, null));

        EventCreateResponse response =
                service.create(host.getId(), request(EventType.BIRTHDAY, null, EVENT_AT, items, null));
        em.flush();
        em.clear();

        List<ChecklistItem> saved = em.createQuery(
                        "select c from ChecklistItem c where c.event.id = :eventId order by c.id", ChecklistItem.class)
                .setParameter("eventId", response.eventId())
                .getResultList();
        assertThat(saved)
                .extracting(
                        ChecklistItem::getContent,
                        ChecklistItem::getMemo,
                        ChecklistItem::getPurchaseUrl,
                        ChecklistItem::isDone)
                .containsExactly(
                        tuple("케이크", "초는 따로 사기", "https://example.com/cake", true), tuple("풍선", null, null, false));
    }

    @Test
    void 리마인드를_같은_순간의_KST_시각으로_저장한다() {
        ReminderWriteRequest reminder =
                new ReminderWriteRequest(OffsetDateTime.parse("2027-01-15T01:00:00Z"), "모임 일정 리마인드", "내일 만나요");

        EventCreateResponse response =
                service.create(null, request(EventType.BIRTHDAY, null, EVENT_AT, null, reminder));
        em.flush();
        em.clear();

        Reminder saved = em.createQuery("select r from Reminder r where r.event.id = :eventId", Reminder.class)
                .setParameter("eventId", response.eventId())
                .getSingleResult();
        assertThat(saved.getRemindAt()).isEqualTo(LocalDateTime.of(2027, 1, 15, 10, 0));
        assertThat(saved.getTitle()).isEqualTo("모임 일정 리마인드");
        assertThat(saved.getMessage()).isEqualTo("내일 만나요");
    }

    @Test
    void 리마인드와_체크리스트가_없으면_그_행을_만들지_않는다() {
        service.create(null, request(EventType.BIRTHDAY, null, EVENT_AT, null, null));
        em.flush();

        assertThat(count("reminders")).isZero();
        assertThat(count("checklist_items")).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-01-01T18:00:00+09:00", "2027-01-01T09:00:00Z", "2027-01-01T04:00:00-05:00"})
    void 일시는_오프셋이_달라도_같은_순간의_KST_시각으로_저장한다(String eventAt) {
        EventCreateResponse response =
                service.create(null, request(EventType.BIRTHDAY, null, OffsetDateTime.parse(eventAt), null, null));
        em.flush();
        em.clear();

        assertThat(em.find(Event.class, response.eventId()).getEventAt())
                .isEqualTo(LocalDateTime.of(2027, 1, 1, 18, 0));
    }

    @Test
    void 세션의_회원_행이_없으면_USER_NOT_FOUND이고_이벤트를_만들지_않는다() {
        assertThatThrownBy(() -> service.create(999_999L, request(EventType.BIRTHDAY, null, EVENT_AT, null, null)))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
        assertThat(count("events")).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void 리마인드_저장이_실패하면_이벤트도_남지_않는다() {
        long before = count("events");
        ReminderWriteRequest tooLong =
                new ReminderWriteRequest(OffsetDateTime.parse("2027-01-15T10:00:00+09:00"), "가".repeat(51), "내일 만나요");

        assertThatThrownBy(() -> service.create(null, request(EventType.BIRTHDAY, null, EVENT_AT, null, tooLong)))
                .isInstanceOf(DataAccessException.class);

        assertThat(count("events")).isEqualTo(before);
    }

    @Test
    void 로그인하지_않은_요청에_체크리스트가_있으면_UNAUTHENTICATED이고_이벤트를_만들지_않는다() {
        List<EventChecklistItemRequest> items = List.of(new EventChecklistItemRequest("케이크", null, null, null));

        assertThatThrownBy(() -> service.create(null, request(EventType.BIRTHDAY, null, EVENT_AT, items, null)))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHENTICATED));
        assertThat(count("events")).isZero();
    }

    @Test
    void 로그인하지_않은_요청의_빈_체크리스트는_없는_것으로_본다() {
        EventCreateResponse response =
                service.create(null, request(EventType.BIRTHDAY, null, EVENT_AT, List.of(), null));

        assertThat(response.hostCode()).isNotNull();
        assertThat(count("checklist_items")).isZero();
    }

    private EventCreateRequest withPhoto(String photoKey) {
        return new EventCreateRequest(
                EventType.BIRTHDAY, null, "생일 파티", EVENT_AT, "우리 집", null, null, null, photoKey, null, null);
    }

    @Test
    void 체크리스트를_담아_만들면_AI_생성_횟수가_1이고_담지_않으면_0이다() {
        User host = persist(new User("1001", "모임장"));
        List<EventChecklistItemRequest> items = List.of(new EventChecklistItemRequest("케이크", null, null, null));

        Long withItems = service.create(host.getId(), request(EventType.BIRTHDAY, null, EVENT_AT, items, null))
                .eventId();
        Long withoutItems = service.create(host.getId(), request(EventType.BIRTHDAY, null, EVENT_AT, null, null))
                .eventId();
        Long emptyItems = service.create(host.getId(), request(EventType.BIRTHDAY, null, EVENT_AT, List.of(), null))
                .eventId();
        em.flush();

        assertThat(raw("select checklist_generation_count from events where id = ?", withItems))
                .hasToString("1");
        assertThat(raw("select checklist_generation_count from events where id = ?", withoutItems))
                .hasToString("0");
        assertThat(raw("select checklist_generation_count from events where id = ?", emptyItems))
                .hasToString("0");
    }

    private EventCreateRequest request(
            EventType eventType,
            String customEventType,
            OffsetDateTime eventAt,
            List<EventChecklistItemRequest> items,
            ReminderWriteRequest reminder) {
        return new EventCreateRequest(
                eventType,
                customEventType,
                "생일 파티",
                eventAt,
                "우리 집",
                LocalDate.of(2027, 1, 10),
                new BigDecimal("30000"),
                "가짜은행 000-000-000000",
                null,
                items,
                reminder);
    }
}
