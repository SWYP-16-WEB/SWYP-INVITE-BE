package com.swyp.invite.checklist.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class OpenAiChecklistClientTest {

    private static final String OK = """
            {"id":"chatcmpl-test","choices":[{"index":0,"finish_reason":"stop","message":{"role":"assistant",
            "content":"{\\"items\\":[\\"생일 케이크 및 초\\",\\"파티용 숫자 풍선\\"]}","refusal":null}}],"usage":{"total_tokens":10}}""";

    private HttpServer openAi;

    private volatile int status = 200;

    private volatile String responseBody = OK;

    private volatile long delayMillis;

    private volatile String authorization;

    private volatile String requestBody;

    private volatile int calls;

    @BeforeEach
    void setUp() throws IOException {
        openAi = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        openAi.createContext("/v1/chat/completions", exchange -> {
            calls++;
            authorization = exchange.getRequestHeaders().getFirst("Authorization");
            requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            try {
                Thread.sleep(delayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        openAi.start();
    }

    @AfterEach
    void tearDown() {
        openAi.stop(0);
    }

    @Test
    void 키와_모델과_추론_끄기와_스키마를_실어_부르고_항목을_꺼낸다() {
        List<String> items = client("test-key").complete("지시문", "입력");

        assertThat(items).containsExactly("생일 케이크 및 초", "파티용 숫자 풍선");
        assertThat(authorization).isEqualTo("Bearer test-key");
        Map<String, Object> request = JsonParserFactory.getJsonParser().parseMap(requestBody);
        assertThat(request)
                .containsEntry("model", "gpt-6-luna")
                .containsEntry("reasoning_effort", "none")
                .containsEntry("temperature", 0.5);
        assertThat(request.get("messages"))
                .isEqualTo(List.of(
                        Map.of("role", "developer", "content", "지시문"), Map.of("role", "user", "content", "입력")));
        Map<?, ?> format = (Map<?, ?>) request.get("response_format");
        Map<?, ?> schema = (Map<?, ?>) format.get("json_schema");
        assertThat(format.get("type")).isEqualTo("json_schema");
        assertThat(schema.get("strict")).isEqualTo(true);
        assertThat(schema.get("schema"))
                .isEqualTo(Map.of(
                        "type",
                        "object",
                        "properties",
                        Map.of("items", Map.of("type", "array", "items", Map.of("type", "string"))),
                        "required",
                        List.of("items"),
                        "additionalProperties",
                        false));
    }

    @Test
    void 오류_응답은_실패이고_로그에는_상태와_오류_종류만_남는다(CapturedOutput output) {
        status = 401;
        responseBody = """
                {"error":{"message":"Incorrect API key provided: secret-in-message","type":"invalid_request_error",
                "param":null,"code":"invalid_api_key"}}""";

        assertFails("test-key");

        assertThat(output)
                .contains("HTTP 401", "type=invalid_request_error", "code=invalid_api_key")
                .doesNotContain("secret-in-message", "test-key");
    }

    @Test
    void 서버_오류와_읽을_수_없는_응답은_실패다() {
        status = 500;
        responseBody = "{}";
        assertFails("test-key");

        status = 200;
        responseBody = "not json";
        assertFails("test-key");

        responseBody = "{\"choices\":[]}";
        assertFails("test-key");

        responseBody = "{\"choices\":[{\"message\":{\"content\":\"목록이 아닌 글\"}}]}";
        assertFails("test-key");

        responseBody = "{\"choices\":[{\"message\":{\"content\":\"{\\\"items\\\":[1,2]}\"}}]}";
        assertFails("test-key");
    }

    @Test
    void 거절한_응답은_실패다() {
        responseBody = "{\"choices\":[{\"message\":{\"content\":null,\"refusal\":\"도와드릴 수 없습니다\"}}]}";

        assertFails("test-key");
    }

    @Test
    void 정한_시간_안에_답이_없으면_기다리지_않고_실패한다() {
        delayMillis = 2_000;
        OpenAiChecklistClient client = client("test-key");
        long started = System.nanoTime();

        assertThatThrownBy(() -> client.complete("지시문", "입력"))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));

        assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofMillis(1_500));
    }

    @Test
    void 키가_없으면_부르지_않고_실패한다() {
        assertFails("");
        assertThat(calls).isZero();
    }

    private void assertFails(String apiKey) {
        assertThatThrownBy(() -> client(apiKey).complete("지시문", "입력"))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.AI_GENERATION_FAILED));
    }

    private OpenAiChecklistClient client(String apiKey) {
        return new OpenAiChecklistClient(
                "http://localhost:" + openAi.getAddress().getPort() + "/v1/chat/completions",
                "gpt-6-luna",
                Duration.ofMillis(300),
                apiKey);
    }
}
