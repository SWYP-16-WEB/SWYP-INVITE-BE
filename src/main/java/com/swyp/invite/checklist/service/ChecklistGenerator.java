package com.swyp.invite.checklist.service;

import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ChecklistGenerator {

    private static final int ITEM_COUNT = 8;
    private static final int MAX_LENGTH = 22;
    private static final DateTimeFormatter EVENT_AT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final OpenAiChecklistClient client;

    public List<String> generate(
            EventType eventType, String customEventType, String title, LocalDateTime eventAt, String place) {
        String input = ChecklistPrompt.user(
                switch (eventType) {
                    case CUSTOM -> customEventType;
                    case RECITAL -> "발표회(프레젠테이션·프로젝트 발표·세미나)";
                    default -> eventType.name();
                },
                title,
                eventAt == null ? null : eventAt.format(EVENT_AT),
                place);
        List<String> items = client.complete(ChecklistPrompt.SYSTEM, input).stream()
                .filter(Objects::nonNull)
                .map(ChecklistGenerator::fit)
                .filter(item -> !item.isEmpty())
                .limit(ITEM_COUNT)
                .toList();
        if (items.size() < ITEM_COUNT) {
            log.warn("AI 체크리스트 생성 실패: 항목 {}개", items.size());
            throw new ApiException(ErrorCode.AI_GENERATION_FAILED);
        }
        return items;
    }

    private static String fit(String item) {
        String text = item.strip().replaceAll("\\s+", " ");
        if (text.length() <= MAX_LENGTH) {
            return text;
        }
        int lastSpace = text.lastIndexOf(' ', MAX_LENGTH);
        if (lastSpace > 0) {
            return text.substring(0, lastSpace);
        }
        return text.substring(0, Character.isHighSurrogate(text.charAt(MAX_LENGTH - 1)) ? MAX_LENGTH - 1 : MAX_LENGTH);
    }
}
