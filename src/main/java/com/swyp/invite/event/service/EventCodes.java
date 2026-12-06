package com.swyp.invite.event.service;

import java.security.SecureRandom;

public final class EventCodes {

    private static final String SHARE_CODE_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";

    private static final int SHARE_CODE_LENGTH = 20;

    private static final String HOST_CODE_CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";

    private static final int HOST_CODE_LENGTH = 16;

    private static final SecureRandom RANDOM = new SecureRandom();

    private EventCodes() {}

    public static String shareCode() {
        return random(SHARE_CODE_CHARS, SHARE_CODE_LENGTH);
    }

    public static String hostCode() {
        return random(HOST_CODE_CHARS, HOST_CODE_LENGTH);
    }

    private static String random(String chars, int length) {
        StringBuilder code = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            code.append(chars.charAt(RANDOM.nextInt(chars.length())));
        }
        return code.toString();
    }
}
