package com.swyp.invite.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;

class KakaoUnlinkClientTest {

    private HttpServer kakao;

    private volatile int status = 200;

    private volatile String responseBody = "{\"id\":1001}";

    private volatile String authorization;

    private volatile String contentType;

    private volatile String requestBody;

    private volatile int calls;

    @BeforeEach
    void setUp() throws IOException {
        kakao = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        kakao.createContext("/v1/user/unlink", exchange -> {
            calls++;
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            contentType = exchange.getRequestHeaders().getFirst("Content-Type");
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        kakao.start();
    }

    @AfterEach
    void tearDown() {
        kakao.stop(0);
    }

    @Test
    void 어드민_키와_회원번호를_실어_연결_해제를_부른다() {
        client("test-admin-key").unlink("1001");

        assertThat(authorization).isEqualTo("KakaoAK test-admin-key");
        assertThat(contentType).startsWith("application/x-www-form-urlencoded");
        assertThat(requestBody).isEqualTo("target_id_type=user_id&target_id=1001");
    }

    @Test
    void 이미_연결이_끊긴_회원이라는_응답은_성공으로_본다() {
        status = 400;
        responseBody = "{\"msg\":\"NotRegisteredUserException\",\"code\":-101}";

        assertThatCode(() -> client("test-admin-key").unlink("1001")).doesNotThrowAnyException();
    }

    @Test
    void 그_밖의_400과_401과_500은_실패다() {
        status = 400;
        responseBody = "{\"msg\":\"invalid\",\"code\":-2}";
        assertThatThrownBy(() -> client("test-admin-key").unlink("1001")).isInstanceOf(RestClientException.class);

        status = 401;
        responseBody = "{\"msg\":\"this access token does not exist\",\"code\":-401}";
        assertThatThrownBy(() -> client("test-admin-key").unlink("1001")).isInstanceOf(RestClientException.class);

        status = 500;
        responseBody = "{}";
        assertThatThrownBy(() -> client("test-admin-key").unlink("1001")).isInstanceOf(RestClientException.class);
    }

    @Test
    void 어드민_키가_없으면_카카오를_부르지_않고_실패한다() {
        assertThatThrownBy(() -> client("").unlink("1001")).isInstanceOf(IllegalStateException.class);
        assertThat(calls).isZero();
    }

    private KakaoUnlinkClient client(String adminKey) {
        return new KakaoUnlinkClient("http://localhost:" + kakao.getAddress().getPort() + "/v1/user/unlink", adminKey);
    }
}
