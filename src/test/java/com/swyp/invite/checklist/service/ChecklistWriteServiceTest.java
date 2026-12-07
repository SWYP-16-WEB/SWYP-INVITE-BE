package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.checklist.dto.ChecklistItemResponse;
import com.swyp.invite.checklist.dto.ChecklistItemWriteRequest;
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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class ChecklistWriteServiceTest extends EntityTestSupport {
    @Autowired
    private ChecklistService service;

    @MockitoBean
    private Clock clock;

    private User host;
    private Event event;
    private ChecklistItem item;

    enum Action {
        ADD,
        UPDATE,
        DONE,
        DELETE
    }

    @BeforeEach
    void setUp() {
        host = persist(new User("checklist-write", "모임장"));
        event = persist(memberEvent(host, "write-share")
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .build());
        item = persist(new ChecklistItem(event, "기존 항목", "기존 메모", "https://example.com/old"));
        now("2027-01-16T23:59:59");
    }

    @Test
    void 추가는_미완료로_DB에_저장되고_조회에서_마지막에_나온다() {
        ChecklistItemResponse added = service.addItem(
                event.getId(),
                host.getId(),
                new ChecklistItemWriteRequest("  케이크 주문  ", "  초 3개  ", "  https://example.com/cake  "));
        em.flush();
        em.clear();
        ChecklistItem stored = em.find(ChecklistItem.class, added.itemId());
        assertThat(stored.getContent()).isEqualTo("케이크 주문");
        assertThat(stored.getMemo()).isEqualTo("초 3개");
        assertThat(stored.getPurchaseUrl()).isEqualTo("https://example.com/cake");
        assertThat(stored.isDone()).isFalse();
        assertThat(service.getChecklist(event.getId(), host.getId()).items())
                .extracting(ChecklistItemResponse::itemId)
                .containsExactly(item.getId(), added.itemId());
    }

    @Test
    void 다른_모임_항목은_세지_않고_49개에서_50개까지_추가한다() {
        fillItems(49, false);
        Event other = persist(
                memberEvent(host, "other-limit").eventAt(event.getEventAt()).build());
        for (int i = 0; i < 50; i++) {
            persist(new ChecklistItem(other, "다른 항목", null, null));
        }
        em.flush();
        em.clear();

        service.addItem(event.getId(), host.getId(), new ChecklistItemWriteRequest("마지막 항목", null, null));
        em.flush();

        assertThat(service.getChecklist(event.getId(), host.getId()).items()).hasSize(50);
        assertThat(service.getChecklist(other.getId(), host.getId()).items()).hasSize(50);
    }

    @ParameterizedTest
    @ValueSource(ints = {50, 51})
    void 이미_50개_이상이면_추가하지_않는다(int total) {
        fillItems(total, false);
        em.flush();
        em.clear();

        expectError(Action.ADD, event.getId(), item.getId(), host.getId(), ErrorCode.VALIDATION_FAILED);
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).hasSize(total);
    }

    @Test
    void 완료한_항목도_상한에_포함한다() {
        item.changeDone(true);
        fillItems(50, true);
        em.flush();
        em.clear();

        expectError(Action.ADD, event.getId(), item.getId(), host.getId(), ErrorCode.VALIDATION_FAILED);
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).hasSize(50);
    }

    @Test
    void 상한이어도_수정과_완료_체크를_허용하고_삭제하면_다시_추가한다() {
        fillItems(50, false);
        em.flush();
        em.clear();
        service.updateItem(
                event.getId(), item.getId(), host.getId(), new ChecklistItemWriteRequest("수정 항목", null, null));
        service.changeDone(event.getId(), item.getId(), host.getId(), true);
        assertThat(service.getChecklist(event.getId(), host.getId()).items())
                .filteredOn(response -> response.itemId().equals(item.getId()))
                .allSatisfy(response -> {
                    assertThat(response.content()).isEqualTo("수정 항목");
                    assertThat(response.isDone()).isTrue();
                });

        service.deleteItem(event.getId(), item.getId(), host.getId());
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).hasSize(49);
        service.addItem(event.getId(), host.getId(), new ChecklistItemWriteRequest("재추가 항목", null, null));
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).hasSize(50);
    }

    @Test
    void 내용_수정은_완료를_유지하며_선택_필드를_지울_수_있다() {
        item.changeDone(true);
        service.updateItem(
                event.getId(), item.getId(), host.getId(), new ChecklistItemWriteRequest("  새 항목  ", "  ", null));
        em.flush();
        em.clear();
        ChecklistItem stored = em.find(ChecklistItem.class, item.getId());
        assertThat(stored.isDone()).isTrue();
        assertThat(stored.getContent()).isEqualTo("새 항목");
        assertThat(stored.getMemo()).isNull();
        assertThat(stored.getPurchaseUrl()).isNull();
    }

    @Test
    void 완료_체크는_내용을_유지하고_같은_상태를_반복_설정해도_반전되지_않는다() {
        service.changeDone(event.getId(), item.getId(), host.getId(), true);
        service.changeDone(event.getId(), item.getId(), host.getId(), true);
        em.flush();
        em.clear();
        assertThat(em.find(ChecklistItem.class, item.getId()).isDone()).isTrue();
        service.changeDone(event.getId(), item.getId(), host.getId(), false);
        em.flush();
        em.clear();
        ChecklistItem stored = em.find(ChecklistItem.class, item.getId());
        assertThat(stored.isDone()).isFalse();
        assertThat(stored.getContent()).isEqualTo("기존 항목");
        assertThat(stored.getMemo()).isEqualTo("기존 메모");
        assertThat(stored.getPurchaseUrl()).isEqualTo("https://example.com/old");
    }

    @Test
    void 삭제는_항목만_지우고_다시_삭제하면_항목_404다() {
        service.deleteItem(event.getId(), item.getId(), host.getId());
        em.flush();
        em.clear();
        assertThat(em.find(ChecklistItem.class, item.getId())).isNull();
        assertThat(em.find(Event.class, event.getId())).isNotNull();
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).isEmpty();
        expectError(Action.DELETE, event.getId(), item.getId(), host.getId(), ErrorCode.CHECKLIST_ITEM_NOT_FOUND);
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void 행사_당일_자정_직전에는_변경할_수_있다(Action action) {
        invoke(action, event.getId(), item.getId(), host.getId());
        em.flush();
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void 행사_다음날_정확히_자정부터_변경을_거절하고_조회는_가능하다(Action action) {
        now("2027-01-17T00:00:00");
        expectError(action, event.getId(), item.getId(), host.getId(), ErrorCode.EVENT_ENDED);
        assertUnchanged();
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void 만료_이후에도_변경은_거절하고_조회는_가능하다(Action action) {
        now("2027-01-18T18:30:00");
        expectError(action, event.getId(), item.getId(), host.getId(), ErrorCode.EVENT_ENDED);
        assertUnchanged();
        assertThat(service.getChecklist(event.getId(), host.getId()).items()).hasSize(1);
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void 보관_기한이_끝나면_EVENT_NOT_FOUND가_우선이다(Action action) {
        now("2028-01-16T18:30:00");
        expectError(action, event.getId(), item.getId(), host.getId(), ErrorCode.EVENT_NOT_FOUND);
        assertUnchanged();
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void 타인과_라이트_호스트의_모임은_변경할_수_없다(Action action) {
        User stranger = persist(new User("stranger-write", "다른 회원"));
        Event light =
                persist(lightEvent("light-write").eventAt(event.getEventAt()).build());
        expectError(action, event.getId(), item.getId(), stranger.getId(), ErrorCode.FORBIDDEN);
        expectError(action, light.getId(), item.getId(), host.getId(), ErrorCode.FORBIDDEN);
        assertUnchanged();
    }

    @ParameterizedTest
    @EnumSource(Action.class)
    void 없는_모임은_404다(Action action) {
        expectError(action, Long.MAX_VALUE, item.getId(), host.getId(), ErrorCode.EVENT_NOT_FOUND);
        assertUnchanged();
    }

    @ParameterizedTest
    @EnumSource(
            value = Action.class,
            names = {"UPDATE", "DONE", "DELETE"})
    void 없는_항목과_다른_모임의_항목은_항목_404다(Action action) {
        Event other = persist(
                memberEvent(host, "other-write").eventAt(event.getEventAt()).build());
        ChecklistItem otherItem = persist(new ChecklistItem(other, "다른 항목", null, null));
        expectError(action, event.getId(), Long.MAX_VALUE, host.getId(), ErrorCode.CHECKLIST_ITEM_NOT_FOUND);
        expectError(action, event.getId(), otherItem.getId(), host.getId(), ErrorCode.CHECKLIST_ITEM_NOT_FOUND);
        assertThat(otherItem.getContent()).isEqualTo("다른 항목");
        assertUnchanged();
    }

    private void fillItems(int total, boolean done) {
        for (int i = 1; i < total; i++) {
            ChecklistItem added = new ChecklistItem(event, "항목 " + i, null, null);
            added.changeDone(done);
            persist(added);
        }
    }

    private void invoke(Action action, Long eventId, Long itemId, Long userId) {
        switch (action) {
            case ADD -> service.addItem(eventId, userId, new ChecklistItemWriteRequest("새 항목", null, null));
            case UPDATE ->
                service.updateItem(eventId, itemId, userId, new ChecklistItemWriteRequest("새 항목", null, null));
            case DONE -> service.changeDone(eventId, itemId, userId, true);
            case DELETE -> service.deleteItem(eventId, itemId, userId);
        }
    }

    private void expectError(Action action, Long eventId, Long itemId, Long userId, ErrorCode code) {
        assertThatThrownBy(() -> invoke(action, eventId, itemId, userId))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    private void assertUnchanged() {
        em.flush();
        em.clear();
        ChecklistItem stored = em.find(ChecklistItem.class, item.getId());
        assertThat(stored.getContent()).isEqualTo("기존 항목");
        assertThat(stored.getMemo()).isEqualTo("기존 메모");
        assertThat(stored.getPurchaseUrl()).isEqualTo("https://example.com/old");
        assertThat(stored.isDone()).isFalse();
    }

    private void now(String time) {
        given(clock.instant()).willReturn(LocalDateTime.parse(time).toInstant(ZoneOffset.ofHours(9)));
    }
}
