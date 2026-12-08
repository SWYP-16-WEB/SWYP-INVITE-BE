package com.swyp.invite.event.controller;

import static com.swyp.invite.global.security.LoginTestSupport.loginAs;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.dto.EventUpdateRequest;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.event.service.EventService;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.SecurityConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.stream.Stream;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(EventController.class)
@Import(SecurityConfig.class)
class EventUpdateControllerTest {

    private static final String BODY = """
            {"title":" 새 제목 ","eventAt":"2027-01-16T18:30:00+09:00","place":"새 장소",
             "rsvpDeadline":"2027-01-14","fee":5000,"settlementInfo":"가짜은행 000-000-000000",
             "photoKey":"invitations/sample.png"}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventService eventService;

    @MockitoBean
    private Clock clock;

    @Test
    void 로그인한_회원의_수정을_서비스에_넘기고_바뀐_이벤트를_200으로_준다() throws Exception {
        Event event = Event.builder()
                .shareCode("event123")
                .eventType(EventType.BIRTHDAY)
                .title("새 제목")
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .place("새 장소")
                .build();
        given(eventService.update(eq(15L), eq(7L), any()))
                .willReturn(MyEventDetailResponse.from(event, EventStatus.IN_PROGRESS, false, null));

        mvc.perform(update(BODY).with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("새 제목"))
                .andExpect(jsonPath("$.eventAt").value("2027-01-16T18:30:00+09:00"))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.attendingCount").isEmpty());

        ArgumentCaptor<EventUpdateRequest> captor = ArgumentCaptor.forClass(EventUpdateRequest.class);
        verify(eventService).update(eq(15L), eq(7L), captor.capture());
        EventUpdateRequest request = captor.getValue();
        assertThat(request.title()).isEqualTo("새 제목");
        assertThat(request.eventAt().toInstant()).isEqualTo(Instant.parse("2027-01-16T09:30:00Z"));
        assertThat(request.fee()).isEqualByComparingTo("5000");
        assertThat(request.photoKey()).isEqualTo("invitations/sample.png");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    void 규칙을_어기면_400이고_걸린_항목을_알려_준다(String rule, String field, String body) throws Exception {
        mvc.perform(update(body).with(loginAs(7L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].field").value(field));
        verifyNoInteractions(eventService);
    }

    static Stream<Arguments> invalidBodies() {
        String base = "\"eventAt\":\"2027-01-16T18:30:00+09:00\"";
        return Stream.of(
                Arguments.of("제목 없음", "title", "{" + base + ",\"place\":\"우리 집\"}"),
                Arguments.of(
                        "제목 17자", "title", "{\"title\":\"" + "가".repeat(17) + "\"," + base + ",\"place\":\"우리 집\"}"),
                Arguments.of("장소 없음", "place", "{\"title\":\"생일 파티\"," + base + "}"),
                Arguments.of("일시 없음", "eventAt", "{\"title\":\"생일 파티\",\"place\":\"우리 집\"}"),
                Arguments.of("참가비 0원", "fee", "{\"title\":\"생일 파티\"," + base + ",\"place\":\"우리 집\",\"fee\":0}"),
                Arguments.of("참가비 소수", "fee", "{\"title\":\"생일 파티\"," + base + ",\"place\":\"우리 집\",\"fee\":1.5}"),
                Arguments.of(
                        "정산정보 41자",
                        "settlementInfo",
                        "{\"title\":\"생일 파티\"," + base + ",\"place\":\"우리 집\",\"settlementInfo\":\"" + "가".repeat(41)
                                + "\"}"));
    }

    @Test
    void 로그인하지_않으면_401이다() throws Exception {
        mvc.perform(update(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(eventService);
    }

    @Test
    void CSRF_토큰이_없으면_403이다() throws Exception {
        mvc.perform(put("/api/v1/events/15")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY)
                        .with(loginAs(7L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
        verifyNoInteractions(eventService);
    }

    @Test
    void 서비스가_던진_에러_코드를_그대로_준다() throws Exception {
        given(eventService.update(eq(15L), eq(7L), any())).willThrow(new ApiException(ErrorCode.EVENT_ENDED));

        mvc.perform(update(BODY).with(loginAs(7L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVENT_ENDED"));
    }

    private MockHttpServletRequestBuilder update(String body) {
        return put("/api/v1/events/15")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .with(csrf());
    }
}
