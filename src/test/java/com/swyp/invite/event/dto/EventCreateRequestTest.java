package com.swyp.invite.event.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.invite.event.entity.EventType;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Test;

class EventCreateRequestTest {

    private static final OffsetDateTime EVENT_AT = OffsetDateTime.parse("2027-01-16T18:30:00+09:00");

    @Test
    void 앞뒤_공백을_떼고_빈_선택_항목은_null이_된다() {
        EventCreateRequest request = new EventCreateRequest(
                EventType.CUSTOM, " 독서 모임 ", "  생일 파티 ", EVENT_AT, " 우리 집 ", null, null, "   ", " ", null, null);

        assertThat(request.photoKey()).isNull();

        assertThat(request.customEventType()).isEqualTo("독서 모임");
        assertThat(request.title()).isEqualTo("생일 파티");
        assertThat(request.place()).isEqualTo("우리 집");
        assertThat(request.settlementInfo()).isNull();
    }

    @Test
    void 직접_입력이_아닌_유형에_실려_온_유형_이름은_버린다() {
        EventCreateRequest request = new EventCreateRequest(
                EventType.BIRTHDAY, "독서 모임", "생일 파티", EVENT_AT, "우리 집", null, null, null, null, null, null);

        assertThat(request.customEventType()).isNull();
    }

    @Test
    void 체크리스트_항목의_글자도_다듬는다() {
        EventChecklistItemRequest item = new EventChecklistItemRequest(" 케이크 ", "  ", "", null);

        assertThat(item.content()).isEqualTo("케이크");
        assertThat(item.memo()).isNull();
        assertThat(item.purchaseUrl()).isNull();
        assertThat(item.isDone()).isNull();
    }
}
