package com.swyp.invite.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class HostCodeVerifierTest {
    private final HostCodeVerifier verifier = new HostCodeVerifier();

    @Test
    void 코드_원문의_SHA256을_소문자_64자_hex로_반환한다() {
        assertThat(verifier.hash("23456789ABCDEFGH"))
                .isEqualTo("1f55571d034cc913bf067dcb0b56be2064461dd73f0d11f2a94d57265b6df2f5");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                " \t23456789ABCDEFGH\n ",
                "23456789abcdefgh",
                "2345-6789-ABCD-EFGH",
                "2345 6789 abcd efgh",
                " 2345-6789 abcd-efgh\n"
            })
    void 공백과_하이픈을_떼고_대문자로_바꿔_같은_해시로_읽는다(String code) {
        assertThat(verifier.hash(code)).isEqualTo(verifier.hash("23456789ABCDEFGH"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"23456789ABCDEFGH", "JKLMNPQRSTUVWXYZ", "ZZZZZZZZZZZZZZZZ", "2222222222222222"})
    void 허용된_32종_문자를_받는다(String code) {
        assertThat(verifier.hash(code)).matches("[0-9a-f]{64}");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(
            strings = {
                " ",
                "23456789ABCDEFG",
                "23456789ABCDEFGHJ",
                "23456789ABCDEFGI",
                "23456789ABCDEFGO",
                "23456789abcdefgi",
                "03456789ABCDEFGH",
                "13456789ABCDEFGH",
                "23456789 ABCDEFG",
                "23456789ABCDEFG가"
            })
    void 잘못된_형식은_원문을_포함하지_않는_인증_오류다(String code) {
        assertThatThrownBy(() -> verifier.hash(code))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.HOST_CODE_INVALID))
                .hasMessage(ErrorCode.HOST_CODE_INVALID.getMessage());
    }
}
