package com.swyp.invite.checklist.service;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParser;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Slf4j
@Component
public class OpenAiChecklistClient {

    private static final String INSTRUCTION_ROLE = "developer";
    private static final String REASONING_EFFORT = "none";
    private static final double TEMPERATURE = 0.5;
    private static final Map<String, Object> RESPONSE_FORMAT = Map.of(
            "type",
            "json_schema",
            "json_schema",
            Map.of(
                    "name",
                    "checklist_items",
                    "strict",
                    true,
                    "schema",
                    Map.of(
                            "type",
                            "object",
                            "properties",
                            Map.of("items", Map.of("type", "array", "items", Map.of("type", "string"))),
                            "required",
                            List.of("items"),
                            "additionalProperties",
                            false)));

    private final JsonParser json = JsonParserFactory.getJsonParser();
    private final RestClient restClient;
    private final String url;
    private final String model;
    private final String apiKey;

    public OpenAiChecklistClient(
            @Value("${app.ai.checklist.url:https://api.openai.com/v1/chat/completions}") String url,
            @Value("${app.ai.checklist.model:gpt-6-luna}") String model,
            @Value("${app.ai.checklist.timeout:10s}") Duration timeout,
            @Value("${OPENAI_API_KEY:}") String apiKey) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(timeout).build());
        factory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().requestFactory(factory).build();
        this.url = url;
        this.model = model;
        this.apiKey = apiKey;
    }

    public List<String> complete(String instructions, String input) {
        if (apiKey.isBlank()) {
            log.warn("AI 체크리스트 생성 실패: OpenAI API 키가 설정되지 않음");
            throw new ApiException(ErrorCode.AI_GENERATION_FAILED);
        }
        try {
            String body = restClient
                    .post()
                    .uri(url)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "model",
                            model,
                            "reasoning_effort",
                            REASONING_EFFORT,
                            "temperature",
                            TEMPERATURE,
                            "messages",
                            List.of(
                                    Map.of("role", INSTRUCTION_ROLE, "content", instructions),
                                    Map.of("role", "user", "content", input)),
                            "response_format",
                            RESPONSE_FORMAT))
                    .retrieve()
                    .body(String.class);
            return items(body);
        } catch (RestClientResponseException e) {
            log.warn("AI 체크리스트 생성 실패: HTTP {} {}", e.getStatusCode().value(), errorSummary(e));
        } catch (RuntimeException e) {
            log.warn("AI 체크리스트 생성 실패: {}", e.getClass().getName());
        }
        throw new ApiException(ErrorCode.AI_GENERATION_FAILED);
    }

    private List<String> items(String body) {
        Map<?, ?> choice = (Map<?, ?>) ((List<?>) json.parseMap(body).get("choices")).get(0);
        Map<?, ?> message = (Map<?, ?>) choice.get("message");
        if (message.get("refusal") != null) {
            throw new IllegalStateException("refusal");
        }
        List<?> items = (List<?>) json.parseMap((String) message.get("content")).get("items");
        return items.stream().map(String.class::cast).toList();
    }

    private String errorSummary(RestClientResponseException e) {
        try {
            Map<?, ?> error =
                    (Map<?, ?>) json.parseMap(e.getResponseBodyAsString()).get("error");
            return "type=" + error.get("type") + " code=" + error.get("code") + " param=" + error.get("param");
        } catch (RuntimeException ignored) {
            return "";
        }
    }
}
