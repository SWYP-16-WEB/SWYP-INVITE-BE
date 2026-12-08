package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.checklist.dto.ChecklistGenerateRequest;
import com.swyp.invite.checklist.dto.ChecklistGenerateResponse;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

class ChecklistGenerationServiceTest {

    private final AiGenerationRateLimiter rateLimiter = mock(AiGenerationRateLimiter.class);

    private final ChecklistGenerator generator = mock(ChecklistGenerator.class);

    private final ChecklistGenerationService service = new ChecklistGenerationService(rateLimiter, generator);

    @Test
    void 한도를_먼저_세고_일시를_한국_시간으로_바꿔_생성한다() {
        given(generator.generate(EventType.HOUSE_PARTY, null, "집들이", LocalDateTime.of(2027, 1, 16, 18, 30), "우리 집"))
                .willReturn(List.of("멀티탭", "종량제 봉투"));

        ChecklistGenerateResponse response = service.generate(
                7L,
                new ChecklistGenerateRequest(
                        EventType.HOUSE_PARTY,
                        "무시되는 값",
                        " 집들이 ",
                        OffsetDateTime.parse("2027-01-16T09:30:00Z"),
                        "우리 집"));

        assertThat(response.items())
                .extracting(ChecklistGenerateResponse.Item::content)
                .containsExactly("멀티탭", "종량제 봉투");
        InOrder order = inOrder(rateLimiter, generator);
        order.verify(rateLimiter).acquire(7L);
        order.verify(generator)
                .generate(EventType.HOUSE_PARTY, null, "집들이", LocalDateTime.of(2027, 1, 16, 18, 30), "우리 집");
    }

    @Test
    void 일시와_장소는_없어도_된다() {
        given(generator.generate(EventType.CUSTOM, "보드게임 모임", "모여라", null, null))
                .willReturn(List.of("보드게임"));

        ChecklistGenerateResponse response =
                service.generate(7L, new ChecklistGenerateRequest(EventType.CUSTOM, " 보드게임 모임 ", "모여라", null, "  "));

        assertThat(response.items()).hasSize(1);
    }

    @Test
    void 직접_입력인데_유형_이름이_없으면_한도를_세지_않고_VALIDATION_FAILED다() {
        assertThatThrownBy(() ->
                        service.generate(7L, new ChecklistGenerateRequest(EventType.CUSTOM, "  ", "모여라", null, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(e.getField()).isEqualTo("customEventType");
                });
        verifyNoInteractions(rateLimiter, generator);
    }

    @Test
    void 한도를_넘으면_AI를_부르지_않는다() {
        doThrow(new ApiException(ErrorCode.TOO_MANY_ATTEMPTS)).when(rateLimiter).acquire(7L);

        assertThatThrownBy(() -> service.generate(
                        7L, new ChecklistGenerateRequest(EventType.BIRTHDAY, null, "생일 파티", null, null)))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TOO_MANY_ATTEMPTS));
        verifyNoInteractions(generator);
    }
}
