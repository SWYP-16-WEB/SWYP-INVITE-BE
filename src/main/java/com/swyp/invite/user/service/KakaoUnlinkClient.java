package com.swyp.invite.user.service;

import java.time.Duration;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@Component
public class KakaoUnlinkClient {

    private static final Pattern NOT_CONNECTED = Pattern.compile("\"code\"\\s*:\\s*-101\\b");

    private final RestClient restClient;
    private final String unlinkUri;
    private final String adminKey;

    public KakaoUnlinkClient(
            @Value("${app.withdrawal.kakao-unlink-uri:https://kapi.kakao.com/v1/user/unlink}") String unlinkUri,
            @Value("${KAKAO_ADMIN_KEY:}") String adminKey) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.unlinkUri = unlinkUri;
        this.adminKey = adminKey;
    }

    public void requireAdminKey() {
        if (adminKey.isBlank()) {
            throw new IllegalStateException("Kakao admin key is not set");
        }
    }

    public void unlink(String kakaoId) {
        requireAdminKey();
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("target_id_type", "user_id");
        form.add("target_id", kakaoId);
        try {
            restClient
                    .post()
                    .uri(unlinkUri)
                    .header(HttpHeaders.AUTHORIZATION, "KakaoAK " + adminKey)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .toBodilessEntity();
        } catch (HttpClientErrorException.BadRequest e) {
            if (!NOT_CONNECTED.matcher(e.getResponseBodyAsString()).find()) {
                throw e;
            }
        }
    }
}
