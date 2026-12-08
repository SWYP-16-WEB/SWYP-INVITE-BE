package com.swyp.invite.checklist.controller;

import static com.swyp.invite.global.security.LoginTestSupport.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.checklist.dto.ChecklistGenerateRequest;
import com.swyp.invite.checklist.dto.ChecklistGenerateResponse;
import com.swyp.invite.checklist.service.ChecklistGenerationService;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.SecurityConfig;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(ChecklistGenerationController.class)
@Import(SecurityConfig.class)
class ChecklistGenerationControllerTest {

    private static final String VALID = "{\"eventType\":\"BIRTHDAY\",\"title\":\"생일 파티\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ChecklistGenerationService service;

    @Test
    void 로그인한_회원의_요청을_다듬어_넘기고_항목을_content로_준다() throws Exception {
        ChecklistGenerateRequest cleaned = new ChecklistGenerateRequest(
                EventType.CUSTOM, "보드게임 모임", "모여라", OffsetDateTime.parse("2027-01-16T09:30:00Z"), "온라인");
        given(service.generate(7L, cleaned)).willReturn(ChecklistGenerateResponse.of(List.of("보드게임", "간단한 다과 세트")));

        mvc.perform(generate("{\"eventType\":\"CUSTOM\",\"customEventType\":\" 보드게임 모임 \",\"title\":\" 모여라 \","
                        + "\"eventAt\":\"2027-01-16T18:30:00+09:00\",\"place\":\"온라인 \"}"))
                .andExpect(status().isOk())
                .andExpect(content()
                        .json(
                                "{\"items\":[{\"content\":\"보드게임\"},{\"content\":\"간단한 다과 세트\"}]}",
                                JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void 입력값이_규칙에_걸리면_AI를_부르지_않고_걸린_항목을_알린다(String field, String body) throws Exception {
        mvc.perform(generate(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value(field));
        verifyNoInteractions(service);
    }

    static Stream<Arguments> invalidBodies() {
        return Stream.of(
                Arguments.of("eventType", "{\"title\":\"생일 파티\"}"),
                Arguments.of("title", "{\"eventType\":\"BIRTHDAY\"}"),
                Arguments.of("title", "{\"eventType\":\"BIRTHDAY\",\"title\":\"   \"}"),
                Arguments.of("title", "{\"eventType\":\"BIRTHDAY\",\"title\":\"" + "가".repeat(17) + "\"}"),
                Arguments.of(
                        "place",
                        "{\"eventType\":\"BIRTHDAY\",\"title\":\"생일 파티\",\"place\":\"" + "가".repeat(17) + "\"}"),
                Arguments.of(
                        "customEventType",
                        "{\"eventType\":\"CUSTOM\",\"customEventType\":\"" + "가".repeat(31) + "\",\"title\":\"모여라\"}"));
    }

    @Test
    void 서비스가_낸_실패를_에러_코드로_답한다() throws Exception {
        given(service.generate(eq(7L), any())).willThrow(new ApiException(ErrorCode.AI_GENERATION_FAILED));
        mvc.perform(generate(VALID))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("AI_GENERATION_FAILED"));

        given(service.generate(eq(8L), any())).willThrow(new ApiException(ErrorCode.TOO_MANY_ATTEMPTS));
        mvc.perform(post("/api/v1/checklist/generate")
                        .with(loginAs(8L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
    }

    @Test
    void 로그인하지_않으면_401이고_CSRF_토큰이_없으면_403이다() throws Exception {
        mvc.perform(post("/api/v1/checklist/generate")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(post("/api/v1/checklist/generate")
                        .with(loginAs(7L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
        verifyNoInteractions(service);
    }

    private MockHttpServletRequestBuilder generate(String body) {
        return post("/api/v1/checklist/generate")
                .with(loginAs(7L))
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
