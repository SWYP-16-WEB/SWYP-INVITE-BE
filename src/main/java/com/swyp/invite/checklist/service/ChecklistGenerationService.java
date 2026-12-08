package com.swyp.invite.checklist.service;

import com.swyp.invite.checklist.dto.ChecklistGenerateRequest;
import com.swyp.invite.checklist.dto.ChecklistGenerateResponse;
import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.TimeConfig;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ChecklistGenerationService {

    private final AiGenerationRateLimiter rateLimiter;
    private final ChecklistGenerator generator;

    public ChecklistGenerateResponse generate(Long userId, ChecklistGenerateRequest request) {
        if (request.eventType() == EventType.CUSTOM && request.customEventType() == null) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "customEventType", "모임 유형을 입력해 주세요");
        }
        rateLimiter.acquire(userId);
        LocalDateTime eventAt = request.eventAt() == null
                ? null
                : request.eventAt().atZoneSameInstant(TimeConfig.KST).toLocalDateTime();
        return ChecklistGenerateResponse.of(generator.generate(
                request.eventType(), request.customEventType(), request.title(), eventAt, request.place()));
    }
}
