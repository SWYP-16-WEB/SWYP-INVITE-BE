package com.swyp.invite.event.controller;

import static com.swyp.invite.global.security.LoginTestSupport.loginAs;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.event.dto.EventStatus;
import com.swyp.invite.event.dto.MyEventDetailResponse;
import com.swyp.invite.event.dto.MyEventResponse;
import com.swyp.invite.event.dto.MyEventsRequest;
import com.swyp.invite.event.dto.MyEventsResponse;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.event.service.MyEventService;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.SecurityConfig;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MyEventController.class)
@Import(SecurityConfig.class)
class MyEventControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private MyEventService service;

    @Test
    void 페이지_기본값과_세션_회원으로_조회하고_목록_필드만_반환한다() throws Exception {
        given(service.getEvents(7L, new MyEventsRequest(null, 0, 10)))
                .willReturn(
                        new MyEventsResponse(List.of(MyEventResponse.from(event(), EventStatus.IN_PROGRESS)), true));
        mvc.perform(get("/api/v1/events").param("userId", "8").with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items":[{"eventId":12,"eventType":"BIRTHDAY","customEventType":null,
                        "title":"생일 파티","eventAt":"2027-01-16T18:30:00+09:00","status":"IN_PROGRESS"}],
                        "hasNext":true}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 지정한_상태와_페이지를_전달하고_빈_목록을_반환한다() throws Exception {
        given(service.getEvents(7L, new MyEventsRequest(EventStatus.DONE, 2, 50)))
                .willReturn(new MyEventsResponse(List.of(), false));
        mvc.perform(get("/api/v1/events")
                        .param("status", "DONE")
                        .param("page", "2")
                        .param("size", "50")
                        .with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items":[],"hasNext":false}
                        """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @CsvSource({"page,-1", "size,0", "size,51", "page,abc", "size,abc", "status,INVALID"})
    void 잘못된_조회_조건은_400이다(String key, String value) throws Exception {
        mvc.perform(get("/api/v1/events").param(key, value).with(loginAs(7L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors").isNotEmpty());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/events", "/api/v1/events/12"})
    void 로그인하지_않으면_401이다(String path) throws Exception {
        mvc.perform(get(path))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(service);
    }

    @Test
    void 상세_응답은_명세의_필드만_포함하고_선택_필드는_null로_유지한다() throws Exception {
        given(service.getEvent(12L, 7L))
                .willReturn(MyEventDetailResponse.from(event(), EventStatus.IN_PROGRESS, false, null));
        mvc.perform(get("/api/v1/events/12").with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"eventId":12,"shareCode":"share123","eventType":"BIRTHDAY","customEventType":null,
                        "title":"생일 파티","eventAt":"2027-01-16T18:30:00+09:00","place":"우리 집",
                        "rsvpDeadline":null,"photoUrl":null,"photoKey":null,"fee":null,"settlementInfo":null,
                        "status":"IN_PROGRESS","edited":false,"attendingCount":null}
                        """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @CsvSource(
            value = {"1|당일 현금 정산", "9999999|", "|당일 현금 정산", "|"},
            delimiter = '|')
    void 상세의_참가비와_정산_정보는_독립적으로_반환하고_미입력은_null로_유지한다(Integer fee, String settlementInfo) throws Exception {
        Event event = event();
        ReflectionTestUtils.setField(event, "fee", fee);
        ReflectionTestUtils.setField(event, "settlementInfo", settlementInfo);
        given(service.getEvent(12L, 7L)).willReturn(MyEventDetailResponse.from(event, EventStatus.DONE, false, 0L));

        mvc.perform(get("/api/v1/events/12").with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(content()
                        .json("{\"fee\":%s,\"settlementInfo\":%s}"
                                .formatted(fee, settlementInfo == null ? "null" : "\"" + settlementInfo + "\"")));
    }

    @Test
    void 만료된_상세도_조회하되_참가비와_정산_정보는_null로_유지한다() throws Exception {
        Event event = event();
        ReflectionTestUtils.setField(event, "fee", 25000);
        ReflectionTestUtils.setField(event, "settlementInfo", "당일 현금 정산");
        given(service.getEvent(12L, 7L)).willReturn(MyEventDetailResponse.from(event, EventStatus.DONE, true, 2L));

        mvc.perform(get("/api/v1/events/12").with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"fee":null,"settlementInfo":null,"attendingCount":2,"status":"DONE"}
                        """));
    }

    @ParameterizedTest
    @CsvSource({"EVENT_NOT_FOUND,404", "FORBIDDEN,403"})
    void 상세_조회_실패는_공통_에러_응답이다(ErrorCode error, int statusCode) throws Exception {
        given(service.getEvent(12L, 7L)).willThrow(new ApiException(error));
        mvc.perform(get("/api/v1/events/12").with(loginAs(7L)))
                .andExpect(status().is(statusCode))
                .andExpect(jsonPath("$.code").value(error.name()))
                .andExpect(jsonPath("$.errors").isEmpty());
    }

    private Event event() {
        Event event = Event.builder()
                .shareCode("share123")
                .eventType(EventType.BIRTHDAY)
                .hostCodeHash("private-hash")
                .title("생일 파티")
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .place("우리 집")
                .build();
        ReflectionTestUtils.setField(event, "id", 12L);
        return event;
    }
}
