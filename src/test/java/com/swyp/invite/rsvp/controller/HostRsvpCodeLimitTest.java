package com.swyp.invite.rsvp.controller;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeAttemptLimiter;
import com.swyp.invite.global.security.SecurityConfig;
import com.swyp.invite.reminder.controller.ReminderController;
import com.swyp.invite.reminder.service.ReminderService;
import com.swyp.invite.rsvp.service.HostRsvpService;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest({HostRsvpController.class, ReminderController.class})
@Import({SecurityConfig.class, HostCodeAttemptLimiter.class})
class HostRsvpCodeLimitTest {

    private static final String RSVPS = "/api/v1/host/rsvps";

    private static final String REMINDER = "/api/v1/host/reminder";

    private static final String IP = "192.0.2.77";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private HostRsvpService hostRsvpService;

    @MockitoBean
    private ReminderService reminderService;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T03:00:00Z"));
        given(hostRsvpService.getRsvps(anyString())).willThrow(new ApiException(ErrorCode.HOST_CODE_INVALID));
        given(reminderService.getByHostCode(anyString())).willThrow(new ApiException(ErrorCode.HOST_CODE_INVALID));
    }

    @Test
    void 참석현황과_리마인드에서_틀린_횟수를_합쳐_세고_다섯번째부터_429다() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(from(get(REMINDER))).andExpect(status().isUnauthorized());
            mvc.perform(from(get(RSVPS))).andExpect(status().isUnauthorized());
        }

        mvc.perform(from(get(RSVPS)))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
        mvc.perform(from(get(REMINDER))).andExpect(status().isTooManyRequests());
    }

    private MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request) {
        return request.header("X-Host-Code", "wrong").with(servletRequest -> {
            servletRequest.setRemoteAddr(IP);
            return servletRequest;
        });
    }
}
