package com.swyp.invite.event.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class EventCodesTest {

    @Test
    void 공유_코드는_소문자와_숫자_20자다() {
        assertThat(Stream.generate(EventCodes::shareCode).limit(200)).allMatch(code -> code.matches("[a-z0-9]{20}"));
    }

    @Test
    void 관리_코드는_헷갈리는_글자를_뺀_숫자와_대문자_16자다() {
        assertThat(Stream.generate(EventCodes::hostCode).limit(200))
                .allMatch(code -> code.matches("[2-9A-HJ-NP-Z]{16}"));
    }

    @Test
    void 여러_번_만들어도_겹치지_않는다() {
        assertThat(Stream.generate(EventCodes::shareCode).limit(1000)).doesNotHaveDuplicates();
        assertThat(Stream.generate(EventCodes::hostCode).limit(1000)).doesNotHaveDuplicates();
    }
}
