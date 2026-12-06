package com.swyp.invite.global.security;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class HostCodeVerifier {
    private static final Pattern FORMAT = Pattern.compile("[2-9A-HJ-NP-Z]{16}");

    public String hash(String rawCode) {
        if (rawCode == null) {
            throw new ApiException(ErrorCode.HOST_CODE_INVALID);
        }
        String code = rawCode.strip().replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (!FORMAT.matcher(code).matches()) {
            throw new ApiException(ErrorCode.HOST_CODE_INVALID);
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 사용할 수 없습니다", e);
        }
    }
}
