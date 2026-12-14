package com.swyp.invite.global.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;

final class KakaoAuthorizationRequests
        implements OAuth2AuthorizationRequestResolver, AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    private static final String FRONTEND_ORIGIN = KakaoAuthorizationRequests.class.getName() + ".frontendOrigin";
    private static final Map<String, String> ALLOWED_ORIGINS = Map.of(
            "localhost:3000", "http://localhost:3000",
            "www.moimzip.kr", "https://www.moimzip.kr");

    private final ClientRegistrationRepository registrations;
    private final LoginProperties properties;
    private final HttpSessionOAuth2AuthorizationRequestRepository sessions =
            new HttpSessionOAuth2AuthorizationRequestRepository();

    KakaoAuthorizationRequests(ClientRegistrationRepository registrations, LoginProperties properties) {
        this.registrations = registrations;
        this.properties = properties;
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return resolver(request).resolve(request);
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String clientRegistrationId) {
        return resolver(request).resolve(request, clientRegistrationId);
    }

    private DefaultOAuth2AuthorizationRequestResolver resolver(HttpServletRequest request) {
        List<String> hosts = Collections.list(request.getHeaders("X-Forwarded-Host"));
        String origin = hosts.size() == 1
                ? ALLOWED_ORIGINS.getOrDefault(hosts.getFirst(), properties.frontendUrl())
                : properties.frontendUrl();
        DefaultOAuth2AuthorizationRequestResolver resolver =
                new DefaultOAuth2AuthorizationRequestResolver(registrations, "/api/v1/auth/login");
        resolver.setAuthorizationRequestCustomizer(
                builder -> builder.redirectUri(origin + "/api/v1/auth/callback/kakao")
                        .attributes(attributes -> attributes.put(FRONTEND_ORIGIN, origin)));
        return resolver;
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return sessions.loadAuthorizationRequest(request);
    }

    @Override
    public void saveAuthorizationRequest(
            OAuth2AuthorizationRequest authorizationRequest, HttpServletRequest request, HttpServletResponse response) {
        sessions.saveAuthorizationRequest(authorizationRequest, request, response);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(
            HttpServletRequest request, HttpServletResponse response) {
        OAuth2AuthorizationRequest authorizationRequest = sessions.removeAuthorizationRequest(request, response);
        if (authorizationRequest != null) {
            request.setAttribute(FRONTEND_ORIGIN, authorizationRequest.getAttribute(FRONTEND_ORIGIN));
        }
        return authorizationRequest;
    }

    String frontendUrl(HttpServletRequest request) {
        return request.getAttribute(FRONTEND_ORIGIN) instanceof String origin ? origin : properties.frontendUrl();
    }
}
