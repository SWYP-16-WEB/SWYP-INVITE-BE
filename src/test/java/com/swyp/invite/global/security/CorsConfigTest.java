package com.swyp.invite.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(controllers = CorsConfigTest.SampleController.class)
@Import({SecurityConfig.class, CorsConfig.class, CorsConfigTest.SampleController.class})
@TestPropertySource(properties = {"app.login.frontend-url=https://moimzip.kr", "app.csrf.cookie-domain=moimzip.kr"})
class CorsConfigTest {

    private static final String FRONTEND = "https://moimzip.kr";

    @Autowired
    private MockMvc mvc;

    @Test
    void 프론트엔드_주소에서_쿠키를_싣고_보내는_요청을_허용한다() throws Exception {
        mvc.perform(options("/api/v1/users/me")
                        .header(HttpHeaders.ORIGIN, FRONTEND)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "X-XSRF-TOKEN, Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600"));
    }

    @Test
    void 다른_주소에서_오는_요청은_막는다() throws Exception {
        mvc.perform(options("/api/v1/users/me")
                        .header(HttpHeaders.ORIGIN, "https://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    }

    @Test
    void CSRF_토큰_쿠키를_프론트엔드가_읽을_수_있는_도메인으로_준다() throws Exception {
        Cookie token = mvc.perform(get("/api/v1/invitations/abc").header(HttpHeaders.ORIGIN, FRONTEND))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, FRONTEND))
                .andReturn()
                .getResponse()
                .getCookie("XSRF-TOKEN");

        assertThat(token.getDomain()).isEqualTo("moimzip.kr");
        assertThat(token.isHttpOnly()).isFalse();
    }

    @RestController
    static class SampleController {

        @GetMapping("/api/v1/invitations/abc")
        void read() {}

        @PatchMapping("/api/v1/users/me")
        void change() {}
    }
}
