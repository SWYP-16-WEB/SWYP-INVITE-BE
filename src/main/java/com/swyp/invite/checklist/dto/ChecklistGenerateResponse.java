package com.swyp.invite.checklist.dto;

import java.util.List;

public record ChecklistGenerateResponse(List<Item> items) {

    public record Item(String content) {}

    public static ChecklistGenerateResponse of(List<String> contents) {
        return new ChecklistGenerateResponse(contents.stream().map(Item::new).toList());
    }
}
