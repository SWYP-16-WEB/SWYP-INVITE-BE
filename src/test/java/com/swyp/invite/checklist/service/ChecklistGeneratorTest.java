package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

class ChecklistGeneratorTest {

    private static final LocalDateTime EVENT_AT = LocalDateTime.of(2027, 1, 16, 18, 30);

    private final OpenAiChecklistClient client = mock(OpenAiChecklistClient.class);

    private final ChecklistGenerator generator = new ChecklistGenerator(client);

    @Test
    void 여덟_개를_받으면_그대로_준다() {
        returns(items(8));

        assertThat(generate()).isEqualTo(items(8));
    }

    @Test
    void 여덟_개보다_많으면_앞의_여덟_개만_쓴다() {
        returns(items(10));

        assertThat(generate()).isEqualTo(items(8));
    }

    @Test
    void 빈_항목을_빼고_여덟_개가_안_되면_AI_GENERATION_FAILED다() {
        List<String> withBlanks = new ArrayList<>(items(7));
        withBlanks.add("");
        withBlanks.add("   ");
        withBlanks.add(null);
        returns(withBlanks);

        assertThatThrownBy(this::generate)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
    }

    @Test
    void 빈_항목은_빼고_뒤의_항목으로_여덟_개를_채운다() {
        List<String> withBlank = new ArrayList<>(items(8));
        withBlank.add(3, " ");
        returns(withBlank);

        assertThat(generate()).isEqualTo(items(8));
    }

    @Test
    void 앞뒤_공백을_떼고_이어진_공백은_하나로_줄인다() {
        List<String> spaced = new ArrayList<>(items(7));
        spaced.add("  생일   케이크\t및 초 ");
        returns(spaced);

        assertThat(generate().get(7)).isEqualTo("생일 케이크 및 초");
    }

    @ParameterizedTest
    @MethodSource("fits")
    void 스물두_자를_넘는_항목은_어절_단위로_자른다(String raw, String expected) {
        List<String> list = new ArrayList<>(items(7));
        list.add(raw);
        returns(list);

        assertThat(generate().get(7)).isEqualTo(expected);
    }

    static Stream<Arguments> fits() {
        return Stream.of(
                Arguments.of("가".repeat(22), "가".repeat(22)),
                Arguments.of("가".repeat(23), "가".repeat(22)),
                Arguments.of(
                        "가".repeat(10) + " " + "나".repeat(10) + " " + "다".repeat(5),
                        "가".repeat(10) + " " + "나".repeat(10)),
                Arguments.of("가".repeat(22) + " 나", "가".repeat(22)),
                Arguments.of("가".repeat(23) + " 나", "가".repeat(22)),
                Arguments.of("가".repeat(5) + " " + "나".repeat(30), "가".repeat(5)),
                Arguments.of("가".repeat(21) + "😀", "가".repeat(21)));
    }

    @Test
    void 정해진_유형은_영문_코드로_넣고_일시는_한국_시간_분까지_넣는다() {
        returns(items(8));

        generator.generate(EventType.HOUSE_PARTY, null, "집들이", EVENT_AT, "우리 집");

        assertThat(input()).isEqualTo("""
                아래 모임 정보를 참고해 필수 준비물 8개를 추천해 주세요.

                - 모임 유형: HOUSE_PARTY
                - 모임 제목: 집들이
                - 행사 일시: 2027-01-16 18:30
                - 행사 장소: 우리 집""");
    }

    @ParameterizedTest
    @MethodSource("recitalContexts")
    void 발표회는_설명형_유형명과_사용자_맥락을_함께_보낸다(String title, String place) {
        returns(items(8));

        generator.generate(EventType.RECITAL, null, title, EVENT_AT, place);

        assertThat(input())
                .contains("- 모임 유형: 발표회(프레젠테이션·프로젝트 발표·세미나)")
                .contains("- 모임 제목: " + title)
                .contains("- 행사 장소: " + place);
    }

    static Stream<Arguments> recitalContexts() {
        return Stream.of(
                Arguments.of("발표회", "미정"), Arguments.of("피아노 정기연주회", "공연장"), Arguments.of("프로젝트 발표", "Zoom 온라인"));
    }

    @Test
    void 직접_입력한_유형은_사용자가_쓴_글로_넣는다() {
        returns(items(8));

        generator.generate(EventType.CUSTOM, "보드게임 모임", "모여라", EVENT_AT, "온라인");

        assertThat(input()).contains("- 모임 유형: 보드게임 모임").doesNotContain("CUSTOM");
    }

    @Test
    void 일시와_장소가_없으면_미입력을_넣는다() {
        returns(items(8));

        generator.generate(EventType.BIRTHDAY, null, "생일 파티", null, null);

        assertThat(input()).contains("- 행사 일시: 미입력").contains("- 행사 장소: 미입력");
    }

    @Test
    void PM의_시스템_프롬프트를_지시문으로_보낸다() {
        returns(items(8));

        generate();

        assertThat(ChecklistPrompt.SYSTEM)
                .startsWith("당신은 한국의 모임 및 이벤트 준비를 돕는 전문 플래너 AI '모임집'입니다.")
                .contains("[필수 출력 규칙]", "6. 예외 입력 방어:", "[출력 포맷]")
                .endsWith("부가 설명을 덧붙이지 마세요.");
        verify(client).complete(eq(ChecklistPrompt.SYSTEM), anyString());
    }

    @Test
    void 발표회_RECITAL은_연주회가_아닌_발표_맥락으로_지시한다() {
        returns(items(8));

        generator.generate(EventType.RECITAL, null, "발표회", EVENT_AT, "강남");

        assertThat(input()).contains("- 모임 유형: 발표회(프레젠테이션·프로젝트 발표·세미나)");
        assertThat(ChecklistPrompt.SYSTEM).contains("RECITAL은 '발표회'", "프레젠테이션·강연·세미나", "음악·공연·연주·피아노가 명시된 경우에만");
    }

    private List<String> generate() {
        return generator.generate(EventType.BIRTHDAY, null, "생일 파티", EVENT_AT, "우리 집");
    }

    private void returns(List<String> items) {
        given(client.complete(anyString(), anyString())).willReturn(items);
    }

    private String input() {
        ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
        verify(client).complete(anyString(), input.capture());
        return input.getValue();
    }

    private static List<String> items(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> "준비물 " + i).toList();
    }
}
