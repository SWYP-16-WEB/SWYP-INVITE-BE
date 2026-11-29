package com.swyp.invite.checklist.dto;

import com.swyp.invite.checklist.entity.ChecklistItem;

public record ChecklistItemResponse(Long itemId, String content, String memo, String purchaseUrl, boolean isDone) {
    public static ChecklistItemResponse from(ChecklistItem item) {
        return new ChecklistItemResponse(
                item.getId(), item.getContent(), item.getMemo(), item.getPurchaseUrl(), item.isDone());
    }
}
