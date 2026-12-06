package com.swyp.invite.event.dto;

import com.swyp.invite.global.Texts;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EventChecklistItemRequest(
        @NotBlank(message = "항목명을 입력해 주세요") @Size(max = 22, message = "항목명은 22자 이하로 입력해 주세요")
        String content,

        @Size(max = 22, message = "메모는 22자 이하로 입력해 주세요") String memo,

        @Size(max = 2000, message = "구매링크는 2,000자 이하로 입력해 주세요")
        @Pattern(regexp = "(?s)https?://.*", message = "구매링크는 http:// 또는 https://로 시작해야 합니다")
        String purchaseUrl,

        Boolean isDone) {

    public EventChecklistItemRequest {
        content = Texts.clean(content);
        memo = Texts.clean(memo);
        purchaseUrl = Texts.clean(purchaseUrl);
    }
}
