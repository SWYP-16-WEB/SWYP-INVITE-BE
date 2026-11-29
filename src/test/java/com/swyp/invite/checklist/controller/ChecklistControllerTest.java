package com.swyp.invite.checklist.controller;

import static com.swyp.invite.global.security.LoginTestSupport.loginAs;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ChecklistController.class)
@Import({SecurityConfig.class, ChecklistService.class, EventTimePolicy.class})
class ChecklistControllerTest {
    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private EventRepository eventRepository;

    @MockitoBean
    private ChecklistItemRepository itemRepository;

    @MockitoBean
    private Clock clock;

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(Instant.parse("2027-01-10T03:00:00Z"));
    }

    @Test
    void 항목_필드만_반환하며_isDone과_null을_유지한다() throws Exception {
        Event event = event();
        ChecklistItem first = new ChecklistItem(event, "케이크 주문", "초 3개", "https://example.com/cake");
        ChecklistItem second = new ChecklistItem(event, "장소 확인", null, null);
        ReflectionTestUtils.setField(first, "id", 31L);
        ReflectionTestUtils.setField(second, "id", 32L);
        ReflectionTestUtils.setField(second, "done", true);
        given(eventRepository.findById(12L)).willReturn(Optional.of(event));
        given(itemRepository.findAllByEventIdOrderByIdAsc(12L)).willReturn(List.of(first, second));

        mvc.perform(get("/api/v1/events/12/checklist").with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"items":[
                          {"itemId":31,"content":"케이크 주문","memo":"초 3개",
                           "purchaseUrl":"https://example.com/cake","isDone":false},
                          {"itemId":32,"content":"장소 확인","memo":null,"purchaseUrl":null,"isDone":true}
                        ]}
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void 항목이_없으면_빈_배열을_반환한다() throws Exception {
        given(eventRepository.findById(12L)).willReturn(Optional.of(event()));
        given(itemRepository.findAllByEventIdOrderByIdAsc(12L)).willReturn(List.of());
        mvc.perform(get("/api/v1/events/12/checklist").with(loginAs(7L)))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"items\":[]}", JsonCompareMode.STRICT));
    }

    @Test
    void 비로그인_요청은_조회_전에_401을_반환한다() throws Exception {
        mvc.perform(get("/api/v1/events/12/checklist"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        verifyNoInteractions(eventRepository, itemRepository);
    }

    @Test
    void 쿼리에_호스트_ID를_넣어도_세션_회원으로_권한을_확인한다() throws Exception {
        given(eventRepository.findById(12L)).willReturn(Optional.of(event()));
        mvc.perform(get("/api/v1/events/12/checklist").param("userId", "7").with(loginAs(8L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(itemRepository);
    }

    @Test
    void 라이트_호스트_이벤트는_403이다() throws Exception {
        Event event = Event.builder().hostCodeHash("private").build();
        given(eventRepository.findById(12L)).willReturn(Optional.of(event));
        mvc.perform(get("/api/v1/events/12/checklist").with(loginAs(7L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        verifyNoInteractions(itemRepository);
    }

    @Test
    void 없는_이벤트는_404와_공통_에러_응답이다() throws Exception {
        given(eventRepository.findById(12L)).willReturn(Optional.empty());
        mvc.perform(get("/api/v1/events/12/checklist").with(loginAs(7L)))
                .andExpect(status().isNotFound())
                .andExpect(content().json("""
                        {"code":"EVENT_NOT_FOUND","message":"존재하지 않는 이벤트입니다","errors":[]}
                        """, JsonCompareMode.STRICT));
        verifyNoInteractions(itemRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2028-01-16T09:30:00Z", "2028-01-16T09:30:01Z"})
    void 보관_기한이_끝나면_항목을_조회하지_않고_404다(String instant) throws Exception {
        given(clock.instant()).willReturn(Instant.parse(instant));
        given(eventRepository.findById(12L)).willReturn(Optional.of(event()));
        mvc.perform(get("/api/v1/events/12/checklist").with(loginAs(7L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EVENT_NOT_FOUND"));
        verifyNoInteractions(itemRepository);
    }

    private Event event() {
        User user = new User("host", "모임장");
        ReflectionTestUtils.setField(user, "id", 7L);
        return Event.builder()
                .hostUser(user)
                .eventAt(LocalDateTime.of(2027, 1, 16, 18, 30))
                .build();
    }
}
