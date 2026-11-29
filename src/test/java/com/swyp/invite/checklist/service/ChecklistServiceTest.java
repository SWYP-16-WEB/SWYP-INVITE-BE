package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.dto.ChecklistResponse;
import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class ChecklistServiceTest extends EntityTestSupport {
    @Autowired
    private ChecklistService service;

    @MockitoBean
    private Clock clock;

    private User host;
    private Event event;

    @BeforeEach
    void setUp() {
        host = persist(new User("checklist-host", "모임장"));
        event = persist(memberEvent(host, "checklist-share")
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .build());
        now("2027-01-10T12:00:00");
    }

    @Test
    void 본인_이벤트의_항목_전체를_ID순으로_완료_여부와_관계없이_반환한다() {
        ChecklistItem first = persist(new ChecklistItem(event, "장소 예약", null, null));
        ChecklistItem second = persist(new ChecklistItem(event, "케이크 주문", "초 3개", "https://example.com/cake"));
        em.createNativeQuery("update checklist_items set is_done = true where id = ?1")
                .setParameter(1, first.getId())
                .executeUpdate();
        Event other = persist(memberEvent(host, "other-share").build());
        persist(new ChecklistItem(other, "다른 모임 항목", null, null));
        em.flush();
        em.clear();

        ChecklistResponse result = service.getChecklist(event.getId(), host.getId());
        assertThat(result.items())
                .extracting(ChecklistItemResponse::itemId)
                .containsExactly(first.getId(), second.getId());
        assertThat(result.items().getFirst())
                .isEqualTo(new ChecklistItemResponse(first.getId(), "장소 예약", null, null, true));
        assertThat(result.items().getLast())
                .isEqualTo(
                        new ChecklistItemResponse(second.getId(), "케이크 주문", "초 3개", "https://example.com/cake", false));
    }

    @Test
    void 체크리스트가_없으면_빈_목록이다() {
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2027-01-17T00:00:00", "2027-01-18T18:29:59", "2027-01-18T18:30:00", "2027-01-18T18:30:01"})
    void 완료되거나_48시간이_지나_만료되어도_계속_조회한다(String time) {
        ChecklistItem item = persist(new ChecklistItem(event, "준비물", null, null));
        em.flush();
        em.clear();
        now(time);
        assertThat(service.getChecklist(event.getId(), host.getId()).items())
                .extracting(ChecklistItemResponse::itemId)
                .containsExactly(item.getId());
    }

    @ParameterizedTest
    @CsvSource({"2028-01-16T18:29:59,true", "2028-01-16T18:30:00,false", "2028-01-16T18:30:01,false"})
    void 삭제_작업이_늦어도_정확히_1년부터_거절한다(String time, boolean visible) {
        persist(new ChecklistItem(event, "준비물", null, null));
        em.flush();
        em.clear();
        now(time);
        if (visible) {
            assertThat(service.getChecklist(event.getId(), host.getId()).items())
                    .hasSize(1);
        } else {
            expectError(event.getId(), host.getId(), ErrorCode.EVENT_NOT_FOUND);
        }
        assertThat(count("checklist_items")).isEqualTo(1);
    }

    @Test
    void 다른_회원과_라이트_호스트의_이벤트는_거절한다() {
        User other = persist(new User("checklist-other", "다른 회원"));
        Event light = persist(lightEvent("light-checklist").build());
        expectError(event.getId(), other.getId(), ErrorCode.FORBIDDEN);
        expectError(light.getId(), host.getId(), ErrorCode.FORBIDDEN);
    }

    @Test
    void 없는_이벤트는_404다() {
        expectError(Long.MAX_VALUE, host.getId(), ErrorCode.EVENT_NOT_FOUND);
    }

    private void now(String time) {
        given(clock.instant()).willReturn(LocalDateTime.parse(time).toInstant(ZoneOffset.ofHours(9)));
    }

    private void expectError(Long eventId, Long userId, ErrorCode code) {
        assertThatThrownBy(() -> service.getChecklist(eventId, userId))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }
}
