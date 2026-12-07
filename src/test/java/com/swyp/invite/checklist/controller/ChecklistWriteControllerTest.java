package com.swyp.invite.checklist.controller;

import static com.swyp.invite.global.security.LoginTestSupport.loginAs;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.checklist.repository.ChecklistItemRepository;
import com.swyp.invite.checklist.service.ChecklistService;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.event.service.EventTimePolicy;
import com.swyp.invite.global.security.SecurityConfig;
import com.swyp.invite.user.entity.User;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChecklistController.class)
@Import({SecurityConfig.class, ChecklistService.class, EventTimePolicy.class})
class ChecklistWriteControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventRepository eventRepository;

    @MockitoBean
    private ChecklistItemRepository itemRepository;

    @MockitoBean
    private Clock clock;

    private Event event;
    private ChecklistItem item;

    @BeforeEach
    void setUp() {
        User host = new User("host", "모임장");
        ReflectionTestUtils.setField(host, "id", 7L);
        event = Event.builder()
                .hostUser(host)
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .build();
        item = new ChecklistItem(event, "케이크 주문", "초 3개", "https://example.com/cake");
        ReflectionTestUtils.setField(item, "id", 31L);
        given(clock.instant()).willReturn(Instant.parse("2027-01-16T14:59:59Z"));
        given(eventRepository.findByIdForUpdate(12L)).willReturn(Optional.of(event));
        given(itemRepository.findByIdAndEventId(31L, 12L)).willReturn(Optional.of(item));
    }

    @Test
    void 추가는_공백을_정리하고_미완료_항목을_201로_반환한다() throws Exception {
        given(itemRepository.countByEventId(12L)).willReturn(49L);
        given(itemRepository.save(any(ChecklistItem.class))).willAnswer(invocation -> {
            ChecklistItem created = invocation.getArgument(0);
            ReflectionTestUtils.setField(created, "id", 32L);
            return created;
        });
        mvc.perform(request(HttpMethod.POST, path("POST"))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                    {"content":"  케이크 주문  ","memo":"   ","purchaseUrl":null}
                    """))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                    {"itemId":32,"content":"케이크 주문","memo":null,"purchaseUrl":null,"isDone":false}
                    """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(longs = {50, 51})
    void 모임의_항목이_50개_이상이면_추가를_400으로_거절한다(long count) throws Exception {
        given(itemRepository.countByEventId(12L)).willReturn(count);

        mvc.perform(request(HttpMethod.POST, path("POST"))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("POST")))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("""
                        {"code":"VALIDATION_FAILED","message":"입력값이 올바르지 않습니다","errors":[]}
                        """, JsonCompareMode.STRICT));
        verify(itemRepository, never()).save(any(ChecklistItem.class));
    }

    @Test
    void PUT은_완료_여부를_유지하고_생략한_선택_값은_지운다() throws Exception {
        item.changeDone(true);
        mvc.perform(request(HttpMethod.PUT, path("PUT"))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"장소 예약\"}"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                    {"itemId":31,"content":"장소 예약","memo":null,"purchaseUrl":null,"isDone":true}
                    """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void PATCH는_원하는_완료_상태를_반환한다(boolean done) throws Exception {
        mvc.perform(request(HttpMethod.PATCH, path("PATCH"))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isDone\":" + done + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isDone").value(done))
                .andExpect(jsonPath("$.content").value("케이크 주문"));
    }

    @Test
    void 삭제는_본문없이_204다() throws Exception {
        mvc.perform(request(HttpMethod.DELETE, path("DELETE")).with(loginAs(7L)).with(csrf()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void 모든_변경은_CSRF_토큰이_필요하다(String method) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path(method))
                        .with(loginAs(7L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(method)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_TOKEN_INVALID"));
        verifyNoInteractions(eventRepository, itemRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void 모든_변경은_로그인이_필요하다(String method) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path(method))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(method)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(eventRepository, itemRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void 다른_회원이_쿼리로_호스트_ID를_보내도_거절한다(String method) throws Exception {
        mvc.perform(request(HttpMethod.valueOf(method), path(method))
                        .param("userId", "7")
                        .with(loginAs(8L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(method)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(itemRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void 행사_다음날_자정부터_모든_변경은_409다(String method) throws Exception {
        given(clock.instant()).willReturn(Instant.parse("2027-01-16T15:00:00Z"));
        mvc.perform(request(HttpMethod.valueOf(method), path(method))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(method)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EVENT_ENDED"));
        verifyNoInteractions(itemRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void 없는_항목은_새_에러_코드로_404다(String method) throws Exception {
        given(itemRepository.findByIdAndEventId(31L, 12L)).willReturn(Optional.empty());
        mvc.perform(request(HttpMethod.valueOf(method), path(method))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body(method)))
                .andExpect(status().isNotFound())
                .andExpect(content().json("""
                    {"code":"CHECKLIST_ITEM_NOT_FOUND","message":"존재하지 않는 체크리스트 항목입니다","errors":[]}
                    """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @CsvSource({"POST,content", "PUT,content", "POST,memo", "PUT,memo", "POST,purchaseUrl", "PUT,purchaseUrl"})
    void 길이_초과는_필드별_400이다(String method, String field) throws Exception {
        String value = field.equals("purchaseUrl") ? "https://example.com/" + "a".repeat(2000) : "가".repeat(23);
        String json = field.equals("content")
                ? "{\"content\":\"" + value + "\"}"
                : "{\"content\":\"준비물\",\"" + field + "\":\"" + value + "\"}";
        mvc.perform(request(HttpMethod.valueOf(method), path(method))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value(field));
        verifyNoInteractions(eventRepository, itemRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"isDone\":null}"})
    void 완료_여부는_생략하거나_null로_보낼_수_없다(String json) throws Exception {
        mvc.perform(request(HttpMethod.PATCH, path("PATCH"))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("isDone"));
        verifyNoInteractions(eventRepository, itemRepository);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"{}", "{\"content\":\"   \"}", "{\"content\":\"준비물\",\"purchaseUrl\":\"ftp://example.com\"}"})
    void 항목명은_필수이고_구매링크는_HTTP_HTTPS만_허용한다(String json) throws Exception {
        mvc.perform(request(HttpMethod.POST, path("POST"))
                        .with(loginAs(7L))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(eventRepository, itemRepository);
    }

    private String path(String method) {
        return "/api/v1/events/12/checklist/items" + (method.equals("POST") ? "" : "/31");
    }

    private String body(String method) {
        return method.equals("PATCH") ? "{\"isDone\":true}" : "{\"content\":\"준비물\"}";
    }
}
