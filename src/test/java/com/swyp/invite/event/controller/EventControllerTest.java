package com.swyp.invite.event.controller;

import static com.swyp.invite.global.security.LoginTestSupport.loginAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.event.dto.EventChecklistItemRequest;
import com.swyp.invite.event.dto.EventCreateRequest;
import com.swyp.invite.event.dto.EventCreateResponse;
import com.swyp.invite.event.service.EventService;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.SecurityConfig;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(EventController.class)
@Import(SecurityConfig.class)
class EventControllerTest {

    private static final String REMIND_AT = "\"2027-01-15T10:00:00+09:00\"";

    private static final String REMIND_TITLE = "\"모임 일정 리마인드\"";

    private static final String REMIND_MESSAGE = "\"내일 만나요\"";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventService eventService;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T15:30:00Z"));
    }

    @Test
    void 로그인하지_않고_만들면_201과_관리_코드를_준다() throws Exception {
        given(eventService.create(isNull(), any()))
                .willReturn(new EventCreateResponse(1L, "abcdefghij0123456789", "ABCDEFGH23456789"));

        mvc.perform(create(body()))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                                {"eventId":1,"shareCode":"abcdefghij0123456789","hostCode":"ABCDEFGH23456789"}
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void 로그인한_회원이_만들면_회원_id를_넘기고_관리_코드는_null로_싣는다() throws Exception {
        given(eventService.create(eq(7L), any())).willReturn(new EventCreateResponse(1L, "abcdefghij0123456789", null));

        mvc.perform(create(body()).with(loginAs(7L)))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                                {"eventId":1,"shareCode":"abcdefghij0123456789","hostCode":null}
                                """, JsonCompareMode.STRICT));
    }

    @Test
    void 다듬은_값과_받은_순간_그대로의_시각을_서비스에_넘긴다() throws Exception {
        mvc.perform(create(body(
                                "title", "\"  생일 파티 \"",
                                "fee", "30000",
                                "settlementInfo", "\"   \"",
                                "customEventType", "\"독서 모임\"",
                                "checklistItems", "[{\"content\":\" 케이크 \",\"isDone\":true},{\"content\":\"풍선\"}]",
                                "reminder", reminder("\"2027-01-15T01:00:00Z\"", "\"리마인드\"", REMIND_MESSAGE)))
                        .with(loginAs(7L)))
                .andExpect(status().isCreated());

        ArgumentCaptor<EventCreateRequest> captor = ArgumentCaptor.forClass(EventCreateRequest.class);
        verify(eventService).create(eq(7L), captor.capture());
        EventCreateRequest request = captor.getValue();
        assertThat(request.title()).isEqualTo("생일 파티");
        assertThat(request.fee()).isEqualByComparingTo("30000");
        assertThat(request.settlementInfo()).isNull();
        assertThat(request.customEventType()).isNull();
        assertThat(request.eventAt().toInstant()).isEqualTo(Instant.parse("2027-01-16T09:30:00Z"));
        assertThat(request.checklistItems())
                .extracting(EventChecklistItemRequest::content, EventChecklistItemRequest::isDone)
                .containsExactly(tuple("케이크", true), tuple("풍선", null));
        assertThat(request.reminder().reminderAt().toInstant()).isEqualTo(Instant.parse("2027-01-15T01:00:00Z"));
        assertThat(request.reminder().title()).isEqualTo("리마인드");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    void 규칙을_어기면_400이고_걸린_항목_하나를_알려_준다(String rule, String field, String body) throws Exception {
        mvc.perform(create(body).with(loginAs(7L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value(field));
        verifyNoInteractions(eventService);
    }

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("유형 없음", "eventType", body("eventType", null)),
                Arguments.of("직접 입력인데 유형 이름 없음", "customEventType", body("eventType", "\"CUSTOM\"")),
                Arguments.of(
                        "직접 입력인데 유형 이름이 공백뿐",
                        "customEventType",
                        body("eventType", "\"CUSTOM\"", "customEventType", "\"  \"")),
                Arguments.of(
                        "직접 입력한 유형 31자",
                        "customEventType",
                        body("eventType", "\"CUSTOM\"", "customEventType", text(31))),
                Arguments.of("제목 없음", "title", body("title", null)),
                Arguments.of("제목이 공백뿐", "title", body("title", "\"   \"")),
                Arguments.of("제목 17자", "title", body("title", text(17))),
                Arguments.of("장소 없음", "place", body("place", null)),
                Arguments.of("장소 17자", "place", body("place", text(17))),
                Arguments.of("일시 없음", "eventAt", body("eventAt", null)),
                Arguments.of("일시가 지금과 같음", "eventAt", body("eventAt", "\"2027-01-11T00:30:00+09:00\"")),
                Arguments.of("마감일이 어제", "rsvpDeadline", body("rsvpDeadline", "\"2027-01-10\"")),
                Arguments.of("참가비 0원", "fee", body("fee", "0")),
                Arguments.of("참가비 음수", "fee", body("fee", "-1000")),
                Arguments.of("참가비 소수", "fee", body("fee", "1.5")),
                Arguments.of("참가비 10,000,000원", "fee", body("fee", "10000000")),
                Arguments.of("정산정보 41자", "settlementInfo", body("settlementInfo", text(41))),
                Arguments.of("체크리스트 51개", "checklistItems", body("checklistItems", items(51))),
                Arguments.of("체크리스트 항목이 null", "checklistItems[0]", body("checklistItems", "[null]")),
                Arguments.of("항목 이름 없음", "checklistItems[0].content", body("checklistItems", "[{\"memo\":\"메모\"}]")),
                Arguments.of(
                        "둘째 항목 이름 23자",
                        "checklistItems[1].content",
                        body("checklistItems", "[{\"content\":\"케이크\"},{\"content\":" + text(23) + "}]")),
                Arguments.of(
                        "메모 23자",
                        "checklistItems[0].memo",
                        body("checklistItems", "[{\"content\":\"케이크\",\"memo\":" + text(23) + "}]")),
                Arguments.of(
                        "구매 링크가 http로 시작하지 않음",
                        "checklistItems[0].purchaseUrl",
                        body("checklistItems", "[{\"content\":\"케이크\",\"purchaseUrl\":\"javascript:alert(1)\"}]")),
                Arguments.of(
                        "구매 링크 2001자",
                        "checklistItems[0].purchaseUrl",
                        body(
                                "checklistItems",
                                "[{\"content\":\"케이크\",\"purchaseUrl\":\"https://example.com/" + "a".repeat(1981)
                                        + "\"}]")),
                Arguments.of(
                        "리마인드 시각 없음",
                        "reminder.reminderAt",
                        body("reminder", reminder(null, REMIND_TITLE, REMIND_MESSAGE))),
                Arguments.of(
                        "리마인드 제목 없음", "reminder.title", body("reminder", reminder(REMIND_AT, null, REMIND_MESSAGE))),
                Arguments.of(
                        "리마인드 제목 29자",
                        "reminder.title",
                        body("reminder", reminder(REMIND_AT, text(29), REMIND_MESSAGE))),
                Arguments.of(
                        "리마인드 내용 없음", "reminder.message", body("reminder", reminder(REMIND_AT, REMIND_TITLE, null))),
                Arguments.of(
                        "리마인드 내용 82자",
                        "reminder.message",
                        body("reminder", reminder(REMIND_AT, REMIND_TITLE, text(82)))),
                Arguments.of(
                        "리마인드 시각이 지금과 같음",
                        "reminder.reminderAt",
                        body("reminder", reminder("\"2027-01-11T00:30:00+09:00\"", REMIND_TITLE, REMIND_MESSAGE))),
                Arguments.of(
                        "리마인드 시각이 일시와 같음",
                        "reminder.reminderAt",
                        body("reminder", reminder("\"2027-01-16T18:30:00+09:00\"", REMIND_TITLE, REMIND_MESSAGE))),
                Arguments.of(
                        "리마인드는 있는데 일시가 없음",
                        "eventAt",
                        body("eventAt", null, "reminder", reminder(REMIND_AT, REMIND_TITLE, REMIND_MESSAGE))));
    }

    @Test
    void 걸린_항목의_안내_문구를_한글로_준다() throws Exception {
        mvc.perform(create(body("eventType", "\"CUSTOM\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("모임 유형을 입력해 주세요"));
        mvc.perform(create(body("title", null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].message").value("제목을 입력해 주세요"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadableBodies")
    void 읽을_수_없는_값은_400이고_errors는_비어_있다(String rule, String body) throws Exception {
        mvc.perform(create(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isEmpty());
        verifyNoInteractions(eventService);
    }

    static Stream<Arguments> unreadableBodies() {
        return Stream.of(
                Arguments.of("없는 유형 이름", body("eventType", "\"PARTY\"")),
                Arguments.of("오프셋이 없는 일시", body("eventAt", "\"2027-01-16T18:30:00\"")),
                Arguments.of("날짜 형식이 아닌 마감일", body("rsvpDeadline", "\"2027/01/12\"")),
                Arguments.of("참거짓이 아닌 완료 여부", body("checklistItems", "[{\"content\":\"케이크\",\"isDone\":\"yes\"}]")));
    }

    @Test
    void 경계_값은_통과한다() throws Exception {
        String item = "{\"content\":" + text(22) + ",\"memo\":" + text(22) + ",\"purchaseUrl\":\"https://example.com/"
                + "a".repeat(1980) + "\"}";
        String body = body(
                "eventType", "\"CUSTOM\"",
                "customEventType", text(30),
                "title", text(16),
                "place", text(16),
                "rsvpDeadline", "\"2027-01-11\"",
                "fee", "9999999",
                "settlementInfo", text(40),
                "checklistItems", Stream.generate(() -> item).limit(50).collect(Collectors.joining(",", "[", "]")),
                "reminder", reminder("\"2027-01-11T00:30:01+09:00\"", text(28), text(81)));

        mvc.perform(create(body).with(loginAs(7L))).andExpect(status().isCreated());

        verify(eventService).create(eq(7L), any());
    }

    @Test
    void 일시는_1초만_뒤여도_받고_행사일보다_늦은_마감일도_받는다() throws Exception {
        mvc.perform(create(body("eventAt", "\"2027-01-11T00:30:01+09:00\""))).andExpect(status().isCreated());
        mvc.perform(create(body("rsvpDeadline", "\"2027-01-20\""))).andExpect(status().isCreated());
    }

    @Test
    void photoKey를_다듬어_서비스에_넘긴다() throws Exception {
        mvc.perform(create(body("photoKey", "\" invitations/sample.png \""))).andExpect(status().isCreated());

        ArgumentCaptor<EventCreateRequest> captor = ArgumentCaptor.forClass(EventCreateRequest.class);
        verify(eventService).create(isNull(), captor.capture());
        assertThat(captor.getValue().photoKey()).isEqualTo("invitations/sample.png");
    }

    @Test
    void 서비스가_항목을_짚어_던진_오류는_errors에_그_항목을_싣는다() throws Exception {
        given(eventService.create(isNull(), any()))
                .willThrow(new ApiException(ErrorCode.VALIDATION_FAILED, "photoKey", "사진을 다시 올려 주세요"));

        mvc.perform(create(body("photoKey", "\"invitations/sample.png\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("입력값이 올바르지 않습니다"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value("photoKey"))
                .andExpect(jsonPath("$.errors[0].message").value("사진을 다시 올려 주세요"));
    }

    @Test
    void CSRF_토큰이_없으면_403이다() throws Exception {
        mvc.perform(post("/api/v1/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
        verifyNoInteractions(eventService);
    }

    @Test
    void 서비스가_던진_에러_코드를_그대로_준다() throws Exception {
        given(eventService.create(eq(7L), any())).willThrow(new ApiException(ErrorCode.USER_NOT_FOUND));

        mvc.perform(create(body()).with(loginAs(7L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER_NOT_FOUND"));
    }

    private MockHttpServletRequestBuilder create(String body) {
        return post("/api/v1/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf());
    }

    private static String body(String... overrides) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("eventType", "\"BIRTHDAY\"");
        fields.put("title", "\"생일 파티\"");
        fields.put("eventAt", "\"2027-01-16T18:30:00+09:00\"");
        fields.put("place", "\"우리 집\"");
        for (int i = 0; i < overrides.length; i += 2) {
            if (overrides[i + 1] == null) {
                fields.remove(overrides[i]);
            } else {
                fields.put(overrides[i], overrides[i + 1]);
            }
        }
        return json(fields);
    }

    private static String reminder(String reminderAt, String title, String message) {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("reminderAt", reminderAt);
        fields.put("title", title);
        fields.put("message", message);
        fields.values().removeIf(Objects::isNull);
        return json(fields);
    }

    private static String json(Map<String, String> fields) {
        return fields.entrySet().stream()
                .map(field -> "\"" + field.getKey() + "\":" + field.getValue())
                .collect(Collectors.joining(",", "{", "}"));
    }

    private static String text(int length) {
        return "\"" + "가".repeat(length) + "\"";
    }

    private static String items(int count) {
        return Stream.generate(() -> "{\"content\":\"케이크\"}").limit(count).collect(Collectors.joining(",", "[", "]"));
    }
}
