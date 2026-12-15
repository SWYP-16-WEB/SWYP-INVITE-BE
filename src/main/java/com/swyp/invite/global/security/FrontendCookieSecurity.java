package com.swyp.invite.global.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.tomcat.util.http.Rfc6265CookieProcessor;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;

final class FrontendCookieSecurity implements CsrfTokenRepository {

    private final String fallback;
    private final CookieCsrfTokenRepository csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();

    FrontendCookieSecurity(String frontendUrl) {
        fallback = frontendUrl == null || frontendUrl.isBlank() ? "http://localhost:3000" : frontendUrl;
    }

    private boolean secure(HttpServletRequest request) {
        return request.isSecure() || FrontendOrigins.resolve(request, fallback).startsWith("https://");
    }

    Rfc6265CookieProcessor cookieProcessor() {
        return new Rfc6265CookieProcessor() {
            @Override
            public String generateHeader(Cookie cookie, HttpServletRequest request) {
                if (request != null
                        && ("JSESSIONID".equals(cookie.getName()) || "XSRF-TOKEN".equals(cookie.getName()))) {
                    cookie.setSecure(secure(request));
                }
                return super.generateHeader(cookie, request);
            }
        };
    }

    @Override
    public CsrfToken generateToken(HttpServletRequest request) {
        return csrf.generateToken(request);
    }

    @Override
    public CsrfToken loadToken(HttpServletRequest request) {
        return csrf.loadToken(request);
    }

    @Override
    public void saveToken(CsrfToken token, HttpServletRequest request, HttpServletResponse response) {
        csrf.saveToken(
                token,
                new HttpServletRequestWrapper(request) {
                    @Override
                    public boolean isSecure() {
                        return secure(request);
                    }
                },
                response);
    }
}
