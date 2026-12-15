package com.swyp.invite.global.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.Map;

final class FrontendOrigins {

    private static final Map<String, String> ALLOWED_ORIGINS = Map.of(
            "localhost:3000", "http://localhost:3000",
            "www.moimzip.kr", "https://www.moimzip.kr");

    private FrontendOrigins() {}

    static String resolve(HttpServletRequest request, String fallback) {
        List<String> hosts = Collections.list(request.getHeaders("X-Forwarded-Host"));
        return hosts.size() == 1 ? ALLOWED_ORIGINS.getOrDefault(hosts.getFirst(), fallback) : fallback;
    }
}
