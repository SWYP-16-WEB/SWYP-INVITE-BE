package com.swyp.invite.rsvp.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.global.security.HostCodeAttemptLimiter;
import com.swyp.invite.global.security.HostCodeVerifier;
import com.swyp.invite.global.security.SecurityConfig;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.ReminderStatus;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.rsvp.repository.RsvpRepository;
import com.swyp.invite.rsvp.service.HostRsvpService;
import com.swyp.invite.rsvp.service.RsvpService;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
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

@WebMvcTest(HostRsvpController.class)
@Import({SecurityConfig.class, HostRsvpService.class, RsvpService.class, EventTimePolicy.class, HostCodeVerifier.class})
class HostRsvpControllerTest {

    private static final String PATH = "/api/v1/host/rsvps";

    private static final String CODE = "23456789ABCDEFGH";

    private static final String HASH = "1f55571d034cc913bf067dcb0b56be2064461dd73f0d11f2a94d57265b6df2f5";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventRepository eventRepository;

    @MockitoBean
    private RsvpRepository rsvpRepository;

    @MockitoBean
    private ReminderRepository reminderRepository;

    @MockitoBean
    private Clock clock;

    @MockitoBean
    private HostCodeAttemptLimiter hostCodeAttempts;

    private Event light;

    @BeforeEach
    void setUp() {
        given(hostCodeAttempts.attempt(anyString(), any()))
                .willAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
        light = event().hostCodeHash(HASH).build();
        ReflectionTestUtils.setField(light, "id", 16L);
        given(clock.instant()).willReturn(Instant.parse("2027-01-17T03:00:00Z"));
        given(eventRepository.findByHostCodeHash(HASH)).willReturn(Optional.of(light));
    }

    @Test
    void 관리_코드로_로그인과_CSRF_없이_참석현황을_회원과_같은_형식으로_받는다() throws Exception {
        given(rsvpRepository.findAllByEventIdOrderByCreatedAtDescIdDesc(16L))
                .willReturn(List.of(
                        response(31L, "응답자A", Attendance.ATTENDING, "guest@example.com", "2027-01-17T02:00:00"),
                        response(18L, "응답자B", Attendance.DECLINED, null, "2027-01-17T01:00:00")));

        mvc.perform(get(PATH).header("X-Host-Code", CODE))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "title": "생일 파티",
                          "eventAt": "2027-01-16T18:30:00+09:00",
                          "reminderStatus": "NONE",
                          "attendingCount": 1,
                          "declinedCount": 1,
                          "rsvps": [
                            {"rsvpId":31,"name":"응답자A","email":"guest@example.com","attendance":"ATTENDING",
                             "respondedAt":"2027-01-17T02:00:00+09:00"},
                            {"rsvpId":18,"name":"응답자B","email":null,"attendance":"DECLINED",
                             "respondedAt":"2027-01-17T01:00:00+09:00"}
                          ]
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 응답을_중간_캐시가_저장하지_않게_한다() throws Exception {
        String cacheControl = mvc.perform(get(PATH).header("X-Host-Code", CODE))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getHeader("Cache-Control");

        assertThat(cacheControl).contains("no-store");
    }

    @Test
    void 소문자와_공백과_하이픈이_섞인_코드도_받는다() throws Exception {
        mvc.perform(get(PATH).header("X-Host-Code", " 2345-6789 abcd-efgh ")).andExpect(status().isOk());
    }

    @Test
    void 헤더가_없으면_401이다() throws Exception {
        mvc.perform(get(PATH))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("HOST_CODE_INVALID"));
        verifyNoInteractions(eventRepository, rsvpRepository, reminderRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"23456789ABCDEFGI", "23456789ABCDEFG", "2222222222222222"})
    void 형식이_틀리거나_없는_코드면_401이다(String code) throws Exception {
        mvc.perform(get(PATH).header("X-Host-Code", code))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("HOST_CODE_INVALID"));
        verifyNoInteractions(rsvpRepository, reminderRepository);
    }

    @Test
    void 코드로_찾은_이벤트가_회원의_것이면_401이다() throws Exception {
        User host = new User("1001", "모임장");
        ReflectionTestUtils.setField(host, "id", 7L);
        given(eventRepository.findByHostCodeHash(HASH))
                .willReturn(Optional.of(event().hostUser(host).build()));

        mvc.perform(get(PATH).header("X-Host-Code", CODE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("HOST_CODE_INVALID"));
        verifyNoInteractions(rsvpRepository, reminderRepository);
    }

    @ParameterizedTest
    @CsvSource({"2027-01-18T09:29:59Z, 200", "2027-01-18T09:30:00Z, 410", "2028-01-16T09:30:00Z, 410"})
    void 행사_시작_48시간부터_410이고_1년이_지나도_410이다(String now, int expected) throws Exception {
        given(clock.instant()).willReturn(Instant.parse(now));

        mvc.perform(get(PATH).header("X-Host-Code", CODE)).andExpect(status().is(expected));
    }

    @Test
    void 만료된_뒤에는_에러_코드가_EVENT_EXPIRED이고_응답을_읽지_않는다() throws Exception {
        given(clock.instant()).willReturn(Instant.parse("2027-01-18T09:30:00Z"));

        mvc.perform(get(PATH).header("X-Host-Code", CODE))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("EVENT_EXPIRED"));
        verifyNoInteractions(rsvpRepository, reminderRepository);
    }

    private Event.EventBuilder event() {
        return Event.builder()
                .shareCode("event123")
                .eventType(EventType.BIRTHDAY)
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .title("생일 파티")
                .place("우리 집");
    }

    private Rsvp response(String name, Attendance attendance, String email, String createdAt) {
        return response(31L, name, attendance, email, createdAt);
    }

    private Rsvp response(Long rsvpId, String name, Attendance attendance, String email, String createdAt) {
        Rsvp rsvp = new Rsvp(light, name, attendance, email, email == null ? null : ReminderStatus.PENDING);
        ReflectionTestUtils.setField(rsvp, "id", rsvpId);
        ReflectionTestUtils.setField(rsvp, "createdAt", LocalDateTime.parse(createdAt));
        return rsvp;
    }
}
