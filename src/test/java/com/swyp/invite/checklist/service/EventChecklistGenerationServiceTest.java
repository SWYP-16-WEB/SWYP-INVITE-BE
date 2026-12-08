package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class EventChecklistGenerationServiceTest extends EntityTestSupport {

    private static final LocalDateTime EVENT_AT = LocalDateTime.of(2026, 12, 25, 19, 0);

    private static final List<String> ITEMS =
            IntStream.rangeClosed(1, 8).mapToObj(i -> "준비물 " + i).toList();

    @Autowired
    private EventChecklistGenerationService service;

    @MockitoBean
    private ChecklistGenerator generator;

    @MockitoBean
    private AiGenerationRateLimiter rateLimiter;

    @MockitoBean
    private Clock clock;

    private User host;

    private Event event;

    @BeforeEach
    void setUp() {
        now("2026-12-20T12:00:00");
        host = persist(new User("1001", "모임장"));
        event = persist(memberEvent(host, "event-a").build());
        em.flush();
        given(generator.generate(EventType.BIRTHDAY, null, "생일 파티", EVENT_AT, "우리 집"))
                .willReturn(ITEMS);
    }

    @Test
    void 항목이_없고_만든_적이_없으면_AI로_여덟_개를_만들어_저장하고_횟수를_올린다() {
        EventChecklistGenerationService.Saved saved = service.generateForEvent(event.getId(), host.getId());
        em.flush();
        em.clear();

        assertThat(saved.created()).isTrue();
        assertThat(saved.checklist().items())
                .extracting(ChecklistItemResponse::content)
                .containsExactlyElementsOf(ITEMS);
        assertThat(saved.checklist().items()).allSatisfy(item -> {
            assertThat(item.itemId()).isNotNull();
            assertThat(item.memo()).isNull();
            assertThat(item.purchaseUrl()).isNull();
            assertThat(item.isDone()).isFalse();
        });
        assertThat(storedContents()).containsExactlyElementsOf(ITEMS);
        assertThat(generationCount()).isEqualTo(1);
        verify(rateLimiter).acquire(host.getId());
    }

    @Test
    void 직접_입력한_유형의_이벤트는_사용자가_쓴_유형을_넘긴다() {
        Event custom = persist(memberEvent(host, "event-custom")
                .eventType(EventType.CUSTOM)
                .eventTypeCustom("보드게임 모임")
                .build());
        em.flush();
        given(generator.generate(EventType.CUSTOM, "보드게임 모임", "생일 파티", EVENT_AT, "우리 집"))
                .willReturn(ITEMS);

        assertThat(service.generateForEvent(custom.getId(), host.getId()).created())
                .isTrue();
    }

    @Test
    void 저장된_항목이_있으면_AI를_부르지_않고_그_목록을_준다() {
        persist(new ChecklistItem(event, "케이크", "초 3개", "https://example.com/cake"));
        em.flush();

        EventChecklistGenerationService.Saved saved = service.generateForEvent(event.getId(), host.getId());

        assertThat(saved.created()).isFalse();
        assertThat(saved.checklist().items())
                .extracting(ChecklistItemResponse::content, ChecklistItemResponse::memo)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("케이크", "초 3개"));
        assertThat(generationCount()).isZero();
        verifyNoInteractions(generator, rateLimiter);
    }

    @Test
    void 항목이_없어도_만든_적이_있으면_AI를_부르지_않고_빈_목록을_준다() {
        event.recordChecklistGeneration();
        em.flush();

        EventChecklistGenerationService.Saved saved = service.generateForEvent(event.getId(), host.getId());
        em.flush();

        assertThat(saved.created()).isFalse();
        assertThat(saved.checklist().items()).isEmpty();
        assertThat(count("checklist_items")).isZero();
        assertThat(generationCount()).isEqualTo(1);
        verifyNoInteractions(generator, rateLimiter);
    }

    @Test
    void AI가_실패하면_저장하지_않고_횟수도_그대로라_다시_부르면_만들어진다() {
        given(generator.generate(any(), any(), any(), any(), any()))
                .willThrow(new ApiException(ErrorCode.AI_GENERATION_FAILED))
                .willReturn(ITEMS);

        assertFails(event.getId(), host.getId(), ErrorCode.AI_GENERATION_FAILED);
        em.flush();
        assertThat(count("checklist_items")).isZero();
        assertThat(generationCount()).isZero();

        assertThat(service.generateForEvent(event.getId(), host.getId()).created())
                .isTrue();
        em.flush();
        assertThat(count("checklist_items")).isEqualTo(8);
    }

    @Test
    void 남의_이벤트와_라이트_호스트의_이벤트는_FORBIDDEN이고_없는_이벤트는_EVENT_NOT_FOUND다() {
        User other = persist(new User("1002", "다른 회원"));
        Event light = persist(lightEvent("event-light").build());
        em.flush();

        assertFails(event.getId(), other.getId(), ErrorCode.FORBIDDEN);
        assertFails(light.getId(), host.getId(), ErrorCode.FORBIDDEN);
        assertFails(999_999L, host.getId(), ErrorCode.EVENT_NOT_FOUND);
        verifyNoInteractions(generator, rateLimiter);
    }

    @Test
    void 행사_다음_날부터_EVENT_ENDED이고_일_년_뒤부터_EVENT_NOT_FOUND다() {
        now("2026-12-25T23:59:59");
        assertThat(service.generateForEvent(event.getId(), host.getId()).created())
                .isTrue();

        Event second = persist(memberEvent(host, "event-b").build());
        em.flush();
        now("2026-12-26T00:00:00");
        assertFails(second.getId(), host.getId(), ErrorCode.EVENT_ENDED);

        now("2027-12-25T19:00:00");
        assertFails(second.getId(), host.getId(), ErrorCode.EVENT_NOT_FOUND);
    }

    @Test
    void 한도를_넘으면_AI를_부르지_않는다() {
        doThrow(new ApiException(ErrorCode.TOO_MANY_ATTEMPTS)).when(rateLimiter).acquire(host.getId());

        assertFails(event.getId(), host.getId(), ErrorCode.TOO_MANY_ATTEMPTS);
        verify(generator, never()).generate(any(), any(), any(), any(), any());
    }

    private void assertFails(Long eventId, Long userId, ErrorCode expected) {
        assertThatThrownBy(() -> service.generateForEvent(eventId, userId))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }

    @SuppressWarnings("unchecked")
    private List<String> storedContents() {
        return em.createNativeQuery("select content from checklist_items where event_id = ?1 order by id")
                .setParameter(1, event.getId())
                .getResultList();
    }

    private int generationCount() {
        return ((Number) raw("select checklist_generation_count from events where id = ?", event.getId())).intValue();
    }

    private void now(String kstTime) {
        given(clock.instant())
                .willReturn(LocalDateTime.parse(kstTime).atZone(TimeConfig.KST).toInstant());
    }
}
