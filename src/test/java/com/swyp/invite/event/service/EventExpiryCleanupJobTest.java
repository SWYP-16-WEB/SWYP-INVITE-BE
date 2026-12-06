package com.swyp.invite.event.service;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.swyp.invite.event.repository.EventRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

class EventExpiryCleanupJobTest {
    private final EventRepository events = mock(EventRepository.class);
    private final EventExpiryCleanupService cleanup = mock(EventExpiryCleanupService.class);
    private final EventTimePolicy timePolicy = mock(EventTimePolicy.class);
    private final EventExpiryCleanupJob job = new EventExpiryCleanupJob(events, cleanup, timePolicy);

    @Test
    void 시각에서_48시간을_뺀_기준으로_최대_100개_이벤트를_각각_처리한다() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 12, 23, 30);
        given(timePolicy.now()).willReturn(now);
        given(events.findExpiredContactCandidateIds(now.minusHours(48), PageRequest.of(0, 100)))
                .willReturn(List.of(1L, 2L));
        job.runOnce();
        verify(cleanup).cleanup(1L);
        verify(cleanup).cleanup(2L);
        verifyNoMoreInteractions(cleanup);
    }

    @Test
    void 한_이벤트의_실패가_다음_이벤트의_정리를_막지_않는다() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 12, 23, 30);
        given(timePolicy.now()).willReturn(now);
        given(events.findExpiredContactCandidateIds(now.minusHours(48), PageRequest.of(0, 100)))
                .willReturn(List.of(1L, 2L));
        doThrow(new IllegalStateException("DB 오류")).when(cleanup).cleanup(1L);
        job.runOnce();
        verify(cleanup).cleanup(2L);
    }
}
