package com.swyp.invite.image.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.SecurityConfig;
import com.swyp.invite.image.config.ImageUploadRateLimitConfig;
import com.swyp.invite.image.dto.ImageUploadResponse;
import com.swyp.invite.image.service.ImageUploadRateLimiter;
import com.swyp.invite.image.service.ImageUploadService;
import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(ImageUploadController.class)
@Import({SecurityConfig.class, ImageUploadRateLimitConfig.class, ImageUploadRateLimiter.class})
class ImageUploadRateLimitTest {
    private static final AtomicInteger IPS = new AtomicInteger();
    private static final Instant START = Instant.parse("2027-01-10T03:00:00Z");
    private static final String BODY = "{\"contentType\":\"image/jpeg\",\"size\":1024}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ImageUploadService service;

    @MockitoBean
    private Clock clock;

    private String ip;

    @BeforeEach
    void setUp() {
        ip = "192.0.2." + IPS.incrementAndGet();
        given(clock.instant()).willReturn(START);
        given(service.issueUploadUrl(any())).willReturn(new ImageUploadResponse("upload", "key", "photo"));
    }

    @Test
    void 스무번까지_허용하고_스물한번째는_공통_429_응답이다() throws Exception {
        for (int i = 0; i < 20; i++) {
            request(ip, BODY).andExpect(status().isCreated());
        }
        request(ip, BODY)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"))
                .andExpect(jsonPath("$.errors").isEmpty());
        request("198.51.100.1", BODY).andExpect(status().isCreated());
    }

    @Test
    void 입력_검증_실패와_JSON_해석_실패도_횟수에_포함한다() throws Exception {
        for (int i = 0; i < 10; i++) {
            request(ip, "{\"contentType\":\"image/jpeg\",\"size\":0}").andExpect(status().isBadRequest());
            request(ip, "{").andExpect(status().isBadRequest());
        }
        request(ip, BODY).andExpect(status().isTooManyRequests());
    }

    @Test
    void 발급_실패도_횟수에_포함한다() throws Exception {
        given(service.issueUploadUrl(any())).willThrow(new ApiException(ErrorCode.UNSUPPORTED_FILE_TYPE));
        for (int i = 0; i < 20; i++) {
            request(ip, BODY).andExpect(status().isUnsupportedMediaType());
        }
        request(ip, BODY).andExpect(status().isTooManyRequests());
    }

    @Test
    void 초과_요청으로_연장되지_않고_정확히_10분부터_다시_허용한다() throws Exception {
        for (int i = 0; i < 20; i++) {
            request(ip, BODY).andExpect(status().isCreated());
        }
        given(clock.instant()).willReturn(START.plusSeconds(599));
        request(ip, BODY).andExpect(status().isTooManyRequests());
        given(clock.instant()).willReturn(START.plusSeconds(600));
        request(ip, BODY).andExpect(status().isCreated());
    }

    private ResultActions request(String address, String body) throws Exception {
        return mvc.perform(post("/api/v1/images")
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
