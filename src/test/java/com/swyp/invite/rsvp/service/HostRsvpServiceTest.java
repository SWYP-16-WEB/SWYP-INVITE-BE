package com.swyp.invite.rsvp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.swyp.invite.event.entity.Event;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeVerifier;
import com.swyp.invite.reminder.dto.ReminderSummaryStatus;
import com.swyp.invite.rsvp.dto.RsvpResponse;
import com.swyp.invite.rsvp.dto.RsvpSummaryResponse;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.ReminderStatus;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class HostRsvpServiceTest extends EntityTestSupport {

    private static final String CODE = "23456789ABCDEFGH";

    private static final LocalDateTime EVENT_AT = LocalDateTime.of(2027, 1, 16, 18, 30);

    @Autowired
    private HostRsvpService service;

    @MockitoBean
    private Clock clock;

    private Event light;

    @BeforeEach
    void setUp() {
        now("2027-01-17T12:00:00");
        light = persist(event("light123")
                .hostCodeHash(new HostCodeVerifier().hash(CODE))
                .eventAt(EVENT_AT)
                .build());
    }

    @Test
    void 관리_코드의_이벤트_응답만_집계해서_준다() {
        persist(new Rsvp(light, "응답자A", Attendance.ATTENDING, "guest@example.com", ReminderStatus.PENDING));
        persist(new Rsvp(light, "응답자B", Attendance.DECLINED, null, null));
        User host = persist(new User("1001", "모임장"));
        Event other = persist(memberEvent(host, "other123").eventAt(EVENT_AT).build());
        persist(new Rsvp(other, "다른 이벤트", Attendance.ATTENDING, null, null));
        em.flush();
        em.clear();

        RsvpSummaryResponse summary = service.getRsvps("2345-6789 abcd-efgh");

        assertThat(summary.title()).isEqualTo("생일 파티");
        assertThat(summary.eventAt().toLocalDateTime()).isEqualTo(EVENT_AT);
        assertThat(summary.reminderStatus()).isEqualTo(ReminderSummaryStatus.NONE);
        assertThat(summary.attendingCount()).isEqualTo(1);
        assertThat(summary.declinedCount()).isEqualTo(1);
        assertThat(summary.rsvps()).extracting(RsvpResponse::name).containsExactlyInAnyOrder("응답자A", "응답자B");
    }

    @Test
    void 없는_코드면_HOST_CODE_INVALID다() {
        assertThatThrownBy(() -> service.getRsvps("2222222222222222"))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.HOST_CODE_INVALID));
    }

    @Test
    void 행사_시작_48시간부터_EVENT_EXPIRED다() {
        now("2027-01-18T18:30:00");

        assertThatThrownBy(() -> service.getRsvps(CODE))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EVENT_EXPIRED));
    }

    private void now(String kstTime) {
        given(clock.instant())
                .willReturn(LocalDateTime.parse(kstTime).atZone(TimeConfig.KST).toInstant());
    }
}
