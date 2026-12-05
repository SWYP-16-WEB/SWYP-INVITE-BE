package com.swyp.invite.reminder.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.HostCodeAttemptLimiter;
import com.swyp.invite.global.security.SecurityConfig;
import com.swyp.invite.reminder.service.ReminderService;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(ReminderController.class)
@Import({SecurityConfig.class, HostCodeAttemptLimiter.class})
class ReminderHostCodeLimitTest {
    private static final AtomicInteger IPS = new AtomicInteger();
    private static final String PATH = "/api/v1/host/reminder";
    private static final String BODY = """
            {"reminderAt":"2027-01-15T12:00:00+09:00","title":"제목","message":"본문"}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ReminderService service;

    @MockitoBean
    private Clock clock;

    private String ip;

    @BeforeEach
    void setUp() {
        ip = "192.0.2." + IPS.incrementAndGet();
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T03:00:00Z"));
        given(service.getByHostCode(anyString())).willThrow(new ApiException(ErrorCode.HOST_CODE_INVALID));
        given(service.putByHostCode(anyString(), any())).willThrow(new ApiException(ErrorCode.HOST_CODE_INVALID));
    }

    @Test
    void GET과_PUT_실패를_합산하고_다섯번째부터_429다() throws Exception {
        for (int i = 0; i < 4; i++) {
            mvc.perform(from(get(PATH).header("X-Host-Code", "wrong"), ip)).andExpect(status().isUnauthorized());
        }
        mvc.perform(from(
                        put(PATH)
                                .header("X-Host-Code", "wrong")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(BODY),
                        ip))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
        mvc.perform(from(get(PATH).header("X-Host-Code", "wrong"), ip)).andExpect(status().isTooManyRequests());
        verify(service, times(4)).getByHostCode("wrong");
        verify(service).putByHostCode(org.mockito.ArgumentMatchers.eq("wrong"), any());
    }

    @Test
    void 위조한_forwarded_헤더로_제한을_우회할_수_없고_다른_IP는_분리된다() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(from(get(PATH).header("X-Host-Code", "wrong"), ip));
        }
        mvc.perform(from(get(PATH).header("X-Host-Code", "wrong").header("X-Forwarded-For", "198.51.100.9"), ip))
                .andExpect(status().isTooManyRequests());
        mvc.perform(from(get(PATH).header("X-Host-Code", "wrong"), "198.51.100.9"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 차단_10분_뒤에는_정상_조회가_가능하다() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(from(get(PATH).header("X-Host-Code", "wrong"), ip));
        }
        org.mockito.Mockito.doReturn(Optional.empty()).when(service).getByHostCode("correct");
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T03:09:59Z"));
        mvc.perform(from(get(PATH).header("X-Host-Code", "correct"), ip)).andExpect(status().isTooManyRequests());
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T03:10:00Z"));
        mvc.perform(from(get(PATH).header("X-Host-Code", "correct"), ip)).andExpect(status().isNoContent());
    }

    private MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request, String clientIp) {
        return request.with(servletRequest -> {
            servletRequest.setRemoteAddr(clientIp);
            return servletRequest;
        });
    }
}
