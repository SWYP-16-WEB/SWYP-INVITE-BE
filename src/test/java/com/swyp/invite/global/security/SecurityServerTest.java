package com.swyp.invite.global.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.swyp.invite.TestcontainersConfiguration;
import com.swyp.invite.event.repository.EventRepository;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@Import({TestcontainersConfiguration.class, SecurityServerTest.ProbeController.class})
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "app.login.frontend-url=https://www.moimzip.kr")
class SecurityServerTest {

    private static final int FOURTEEN_DAYS = 14 * 24 * 60 * 60;

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @Autowired
    private ApplicationContext context;

    @ParameterizedTest
    @CsvSource({"www.moimzip.kr,true", "localhost:3000,false", "attacker.example,true", "localhost:3000.evil,true"})
    void 프론트_주소에_따라_세션과_CSRF_쿠키의_Secure를_설정한다(String host, boolean secure) throws Exception {
        HttpResponse<String> response = get("/api/v1/invitations/session", "X-Forwarded-Host", host);

        for (String name : new String[] {"JSESSIONID", "XSRF-TOKEN"}) {
            assertThat(response.headers().allValues("set-cookie"))
                    .filteredOn(cookie -> cookie.startsWith(name + "="))
                    .singleElement()
                    .satisfies(cookie -> {
                        assertThat(cookie.contains("; Secure")).isEqualTo(secure);
                        assertThat(cookie.contains("HttpOnly")).isEqualTo(name.equals("JSESSIONID"));
                    });
        }
    }

    @Test
    void 전달_호스트가_없거나_여러_개면_HTTPS_기본_주소의_쿠키를_쓴다() throws Exception {
        for (HttpResponse<String> response : List.of(
                get("/api/v1/invitations/session"),
                get("/api/v1/invitations/session", "X-Forwarded-Host", "localhost:3000,www.moimzip.kr"),
                get(
                        "/api/v1/invitations/session",
                        "X-Forwarded-Host",
                        "localhost:3000",
                        "X-Forwarded-Host",
                        "localhost:3000"))) {
            assertThat(response.headers().allValues("set-cookie"))
                    .filteredOn(cookie -> cookie.startsWith("JSESSIONID=") || cookie.startsWith("XSRF-TOKEN="))
                    .hasSize(2)
                    .allSatisfy(cookie -> assertThat(cookie).contains("; Secure"));
        }
    }

    @ParameterizedTest
    @CsvSource({"www.moimzip.kr,true", "localhost:3000,false"})
    void 카카오_로그인_시작도_같은_주소_기준으로_콜백과_쿠키를_만든다(String host, boolean secure) throws Exception {
        HttpResponse<String> response = get("/api/v1/auth/login/kakao", "X-Forwarded-Host", host);

        assertThat(response.statusCode()).isEqualTo(302);
        String origin = secure ? "https://www.moimzip.kr" : "http://localhost:3000";
        assertThat(response.headers().firstValue("location"))
                .hasValueSatisfying(location -> assertThat(URLDecoder.decode(location, StandardCharsets.UTF_8))
                        .contains("redirect_uri=" + origin + "/api/v1/auth/callback/kakao"));
        assertThat(response.headers().allValues("set-cookie"))
                .filteredOn(cookie -> cookie.startsWith("JSESSIONID=") || cookie.startsWith("XSRF-TOKEN="))
                .hasSize(2)
                .allSatisfy(cookie -> assertThat(cookie.contains("; Secure")).isEqualTo(secure));
    }

    @ParameterizedTest
    @CsvSource({"www.moimzip.kr,true", "localhost:3000,false"})
    void 로그아웃으로_지우는_세션과_CSRF_쿠키도_같은_Secure_기준을_쓴다(String host, boolean secure) throws Exception {
        HttpResponse<String> first = get("/api/v1/invitations/session", "X-Forwarded-Host", host);
        String token = cookieValue(first, "XSRF-TOKEN");
        HttpResponse<String> response = http.send(
                request("/api/v1/auth/logout")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .header("X-Forwarded-Host", host)
                        .header("Cookie", "JSESSIONID=" + cookieValue(first, "JSESSIONID") + "; XSRF-TOKEN=" + token)
                        .header("X-XSRF-TOKEN", token)
                        .build(),
                BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.headers().allValues("set-cookie"))
                .filteredOn(cookie -> cookie.startsWith("JSESSIONID=") || cookie.startsWith("XSRF-TOKEN="))
                .hasSize(2)
                .allSatisfy(cookie -> {
                    assertThat(HttpCookie.parse(cookie).getFirst().getMaxAge()).isZero();
                    assertThat(cookie.contains("; Secure")).isEqualTo(secure);
                });
    }

    @Test
    void 회원_API는_로그인_없이_401과_공통_에러_모양을_준다() throws Exception {
        HttpResponse<String> response = get("/api/v1/users/me");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("content-type"))
                .hasValueSatisfying(type -> assertThat(type).startsWith("application/json"));
        assertThat(response.body()).contains("\"code\":\"UNAUTHENTICATED\"", "\"errors\":[]");
    }

    @Test
    void 로그인하지_않은_요청은_서버에_세션을_만들지_않는다() throws Exception {
        assertThat(get("/api/v1/users/me").headers().allValues("set-cookie"))
                .noneMatch(cookie -> cookie.startsWith("JSESSIONID="));
    }

    @Test
    void 쓸_수_없는_기본_계정과_비밀번호를_만들지_않는다() {
        assertThat(context.getBeanNamesForType(UserDetailsService.class)).isEmpty();
    }

    @Test
    void 공개_API에서_난_예외는_401로_바뀌지_않는다() throws Exception {
        assertThat(get("/api/v1/invitations/boom").statusCode()).isEqualTo(500);
    }

    @Test
    void 공개_경로_아래의_없는_주소는_404다() throws Exception {
        assertThat(get("/api/v1/invitations/a/b/c").statusCode()).isEqualTo(404);
    }

    @Test
    void 세션_쿠키와_서버의_세션은_14일_동안_유지된다() throws Exception {
        HttpResponse<String> response = get("/api/v1/invitations/session");

        assertThat(response.body()).isEqualTo(String.valueOf(FOURTEEN_DAYS));
        assertThat(response.headers().allValues("set-cookie"))
                .filteredOn(cookie -> cookie.startsWith("JSESSIONID="))
                .singleElement()
                .satisfies(cookie -> assertThat(cookie).contains("Max-Age=" + FOURTEEN_DAYS, "HttpOnly"));
    }

    @Test
    void 세션_쿠키를_실어_다시_요청해도_쿠키의_수명은_늘어나지_않는다() throws Exception {
        String session = get("/api/v1/invitations/session").headers().allValues("set-cookie").stream()
                .filter(cookie -> cookie.startsWith("JSESSIONID="))
                .map(cookie -> cookie.substring(0, cookie.indexOf(';')))
                .findFirst()
                .orElseThrow();

        assertThat(get("/api/v1/invitations/session", "Cookie", session)
                        .headers()
                        .allValues("set-cookie"))
                .noneMatch(cookie -> cookie.startsWith("JSESSIONID="));
    }

    @Test
    void 서버가_모르는_세션_쿠키로_공개_API를_부르면_로그인하지_않은_요청으로_받는다() throws Exception {
        assertThat(get("/api/v1/invitations/session", "Cookie", "JSESSIONID=unknown")
                        .statusCode())
                .isEqualTo(200);
    }

    @Test
    void API_문서_화면은_로그인_없이_열린다() throws Exception {
        assertThat(get("/swagger-ui/index.html").statusCode()).isEqualTo(200);
        assertThat(get("/v3/api-docs").statusCode()).isEqualTo(200);
    }

    @Test
    void API_문서_화면은_값을_바꾸는_요청에_CSRF_토큰을_싣는다() throws Exception {
        assertThat(get("/swagger-ui/swagger-initializer.js").body()).contains("X-XSRF-TOKEN");
    }

    @Test
    void 응답으로_받은_CSRF_쿠키의_값을_헤더에_실어_로그아웃한다() throws Exception {
        String token = get("/api/v1/invitations/session").headers().allValues("set-cookie").stream()
                .filter(cookie -> cookie.startsWith("XSRF-TOKEN="))
                .map(cookie -> cookie.substring("XSRF-TOKEN=".length(), cookie.indexOf(';')))
                .findFirst()
                .orElseThrow();

        HttpResponse<String> response = http.send(
                request("/api/v1/auth/logout")
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .header("Cookie", "XSRF-TOKEN=" + token)
                        .header("X-XSRF-TOKEN", token)
                        .build(),
                BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(204);
    }

    @Test
    void 서버가_모르는_세션_쿠키로_이벤트를_만들면_401을_주고_그_쿠키를_지운다() throws Exception {
        EventRepository events = context.getBean(EventRepository.class);
        long before = events.count();
        String token = cookieValue(get("/api/v1/invitations/session"), "XSRF-TOKEN");

        HttpResponse<String> response = createEvent(token, "JSESSIONID=unknown");

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body()).contains("\"code\":\"UNAUTHENTICATED\"");
        assertThat(response.headers().allValues("set-cookie"))
                .filteredOn(cookie -> cookie.startsWith("JSESSIONID=;"))
                .singleElement()
                .satisfies(cookie -> assertThat(cookie).contains("Path=/", "1970"));
        assertThat(events.count()).isEqualTo(before);
    }

    @Test
    void 서버가_아는_로그인_전_세션의_쿠키로는_라이트_호스트의_이벤트를_만든다() throws Exception {
        EventRepository events = context.getBean(EventRepository.class);
        HttpResponse<String> first = get("/api/v1/invitations/session");

        HttpResponse<String> response =
                createEvent(cookieValue(first, "XSRF-TOKEN"), "JSESSIONID=" + cookieValue(first, "JSESSIONID"));

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).contains("\"hostCode\":\"");
        events.deleteAll();
    }

    private HttpResponse<String> createEvent(String token, String sessionCookie)
            throws IOException, InterruptedException {
        String body = "{\"eventType\":\"BIRTHDAY\",\"title\":\"생일 파티\",\"eventAt\":\""
                + OffsetDateTime.now().plusDays(30) + "\",\"place\":\"우리 집\"}";
        return http.send(
                request("/api/v1/events")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .header("Content-Type", "application/json")
                        .header("Cookie", "XSRF-TOKEN=" + token + "; " + sessionCookie)
                        .header("X-XSRF-TOKEN", token)
                        .build(),
                BodyHandlers.ofString());
    }

    private String cookieValue(HttpResponse<String> response, String name) {
        return response.headers().allValues("set-cookie").stream()
                .filter(cookie -> cookie.startsWith(name + "="))
                .map(cookie -> cookie.substring(name.length() + 1, cookie.indexOf(';')))
                .findFirst()
                .orElseThrow();
    }

    private HttpResponse<String> get(String path, String... headers) throws IOException, InterruptedException {
        HttpRequest.Builder request = request(path);
        if (headers.length > 0) {
            request.headers(headers);
        }
        return http.send(request.build(), BodyHandlers.ofString());
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    @RestController
    static class ProbeController {

        @GetMapping("/api/v1/invitations/boom")
        void boom() {
            throw new IllegalStateException("boom");
        }

        @GetMapping("/api/v1/invitations/session")
        int session(HttpSession session) {
            return session.getMaxInactiveInterval();
        }
    }
}
