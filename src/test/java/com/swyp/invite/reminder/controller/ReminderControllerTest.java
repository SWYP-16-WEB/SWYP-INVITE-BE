package com.swyp.invite.reminder.controller;

import static com.swyp.invite.global.security.LoginTestSupport.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.reminder.entity.ReminderStatus;
import com.swyp.invite.reminder.repository.ReminderRepository;
import com.swyp.invite.reminder.service.ReminderService;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ReminderController.class)
@Import({SecurityConfig.class, ReminderService.class, EventTimePolicy.class, HostCodeVerifier.class})
class ReminderControllerTest {
    private static final String MEMBER = "/api/v1/events/15/reminder";
    private static final String LIGHT = "/api/v1/host/reminder";
    private static final String CODE = "23456789ABCDEFGH";
    private static final String HASH = "1f55571d034cc913bf067dcb0b56be2064461dd73f0d11f2a94d57265b6df2f5";
    private static final String BODY = """
            {"reminderAt":"2027-01-15T12:00:00+09:00","title":"모임 알림","message":"내일 만나요"}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventRepository events;

    @MockitoBean
    private ReminderRepository reminders;

    @MockitoBean
    private Clock clock;

    @MockitoBean
    private HostCodeAttemptLimiter hostCodeAttempts;

    private Event member;
    private Event light;

    @BeforeEach
    void setUp() {
        given(hostCodeAttempts.attempt(anyString(), any()))
                .willAnswer(invocation -> ((java.util.function.Supplier<?>) invocation.getArgument(1)).get());
        User host = new User("reminder-host", "모임장");
        ReflectionTestUtils.setField(host, "id", 7L);
        member = event().hostUser(host).build();
        light = event().hostCodeHash(HASH).build();
        ReflectionTestUtils.setField(member, "id", 15L);
        ReflectionTestUtils.setField(light, "id", 16L);
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T03:00:00Z"));
        given(events.findById(15L)).willReturn(Optional.of(member));
        given(events.findByIdForUpdate(15L)).willReturn(Optional.of(member));
        given(events.findByHostCodeHash(HASH)).willReturn(Optional.of(light));
        given(events.findByHostCodeHashForUpdate(HASH)).willReturn(Optional.of(light));
        given(reminders.save(any(Reminder.class))).willAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void 회원의_설정이_없으면_본문없이_204다() throws Exception {
        mvc.perform(get(MEMBER).with(loginAs(7L)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @Test
    void 라이트는_로그인과_CSRF없이_조회하고_앞뒤_공백을_허용한다() throws Exception {
        given(reminders.findByEventId(16L)).willReturn(Optional.of(reservation(light)));
        mvc.perform(get(LIGHT).header("X-Host-Code", "  " + CODE + "  "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reminderAt").value("2027-01-15T12:00:00+09:00"))
                .andExpect(jsonPath("$.title").value("모임 알림"))
                .andExpect(jsonPath("$.message").value("내일 만나요"));
    }

    @Test
    void 회원은_저장된_설정을_조회한다() throws Exception {
        given(reminders.findByEventId(15L)).willReturn(Optional.of(reservation(member)));
        mvc.perform(get(MEMBER).with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reminderAt").value("2027-01-15T12:00:00+09:00"));
    }

    @Test
    void 회원_최초_저장은_200과_설정을_반환한다() throws Exception {
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("모임 알림"));
    }

    @Test
    void 라이트는_CSRF없이_저장한다() throws Exception {
        mvc.perform(put(LIGHT)
                        .header("X-Host-Code", CODE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("내일 만나요"));
    }

    @Test
    void 로그인하지_않은_회원_조회는_401이다() throws Exception {
        mvc.perform(get(MEMBER))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(events, reminders);
    }

    @Test
    void 회원_PUT은_CSRF가_필요하다() throws Exception {
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
        verifyNoInteractions(events, reminders);
    }

    @Test
    void 타인_이벤트는_403이다() throws Exception {
        mvc.perform(get(MEMBER).with(loginAs(8L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void 없는_이벤트는_404다() throws Exception {
        mvc.perform(get("/api/v1/events/99/reminder").with(loginAs(7L))).andExpect(status().isNotFound());
    }

    @Test
    void 관리_코드_헤더가_없으면_로그인해도_401이다() throws Exception {
        mvc.perform(get(LIGHT).with(loginAs(7L)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("HOST_CODE_INVALID"));
        mvc.perform(put(LIGHT).contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("HOST_CODE_INVALID"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"23456789abcdefgh", "23456789ABCDEFGI", "23456789ABCDEFG", "23456789 ABCDEFG", " "})
    void 잘못된_관리_코드_형식을_거절한다(String code) throws Exception {
        mvc.perform(get(LIGHT).header("X-Host-Code", code))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("HOST_CODE_INVALID"));
        verifyNoInteractions(events, reminders);
    }

    @Test
    void 존재하지_않는_관리_코드는_401이다() throws Exception {
        mvc.perform(get(LIGHT).header("X-Host-Code", "2222222222222222"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("HOST_CODE_INVALID"));
    }

    @Test
    void 관리_코드로_회원_이벤트에는_접근할_수_없다() throws Exception {
        given(events.findByHostCodeHash(HASH)).willReturn(Optional.of(member));
        mvc.perform(get(LIGHT).header("X-Host-Code", CODE)).andExpect(status().isUnauthorized());
    }

    @Test
    void 행사_시작부터_회원과_라이트의_조회_저장을_모두_차단한다() throws Exception {
        given(clock.instant()).willReturn(Instant.parse("2027-01-16T09:30:00Z"));
        mvc.perform(get(MEMBER).with(loginAs(7L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REMINDER_CLOSED"));
        mvc.perform(get(LIGHT).header("X-Host-Code", CODE))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REMINDER_CLOSED"));
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REMINDER_CLOSED"));
        mvc.perform(put(LIGHT)
                        .header("X-Host-Code", CODE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REMINDER_CLOSED"));
        verifyNoInteractions(reminders);
    }

    @Test
    void 발송_완료는_수정을_거절한다() throws Exception {
        Reminder sent = reservation(member);
        ReflectionTestUtils.setField(sent, "status", ReminderStatus.SENT);
        given(reminders.findByEventId(15L)).willReturn(Optional.of(sent));
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REMINDER_ALREADY_SENT"));
    }

    @Test
    void 잠금_조회가_끝난_뒤의_현재시각으로_행사_시작을_판단한다() throws Exception {
        given(events.findByIdForUpdate(15L)).willAnswer(invocation -> {
            given(clock.instant()).willReturn(Instant.parse("2027-01-16T09:30:00Z"));
            return Optional.of(member);
        });
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REMINDER_CLOSED"));
        verifyNoInteractions(reminders);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "{\"reminderAt\":\"2027-01-15T12:00:00+09:00\",\"title\":\" \",\"message\":\"내용\"}",
                "{\"reminderAt\":\"invalid\",\"title\":\"제목\",\"message\":\"내용\"}",
                "{\"reminderAt\":\"2027-01-15T12:00:00\",\"title\":\"제목\",\"message\":\"내용\"}"
            })
    void 필수값과_오프셋을_포함한_날짜_형식을_검사한다(String body) throws Exception {
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void 제목28자_본문81자는_허용하고_초과하면_필드_오류를_반환한다() throws Exception {
        String body = "{\"reminderAt\":\"2027-01-15T12:00:00+09:00\",\"title\":\"%s\",\"message\":\"%s\"}";
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted("가".repeat(28), "나".repeat(81))))
                .andExpect(status().isOk());
        mvc.perform(put(MEMBER)
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted("가".repeat(29), "나".repeat(82))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(2));
    }

    private Event.EventBuilder event() {
        return Event.builder()
                .shareCode("reminder-share")
                .eventType(EventType.BIRTHDAY)
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .title("모임")
                .place("집");
    }

    private Reminder reservation(Event event) {
        return new Reminder(event, LocalDateTime.of(2027, 1, 15, 12, 0), "모임 알림", "내일 만나요");
    }
}
