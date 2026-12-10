package com.swyp.invite.global.docs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.swyp.invite.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OpenApiDocsTest {

    private static final String ERROR_SCHEMA = "#/components/schemas/ApiErrorResponse";

    @Autowired
    private MockMvc mvc;

    private DocumentContext docs;

    @BeforeEach
    void load() throws Exception {
        docs = JsonPath.parse(mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void 제목과_세션_인증과_에러_본문의_모양을_싣는다() {
        assertThat(docs.<String>read("$.info.title")).isEqualTo("모임집(Zip) API");
        assertThat(docs.<Map<String, Object>>read("$.components.securitySchemes.session"))
                .containsEntry("type", "apiKey")
                .containsEntry("in", "cookie")
                .containsEntry("name", "JSESSIONID");
        assertThat(docs.<Map<String, Object>>read("$.components.schemas.ApiErrorResponse.properties"))
                .containsKeys("code", "message", "errors");
    }

    @ParameterizedTest
    @MethodSource("ownedOperations")
    void 백엔드_A의_API는_요약과_성공_코드와_에러_코드를_싣는다(String method, String path, List<String> statuses, List<String> errorCodes) {
        Map<String, Object> operation = docs.read("$.paths['" + path + "']." + method);
        assertThat((String) operation.get("summary")).isNotBlank();
        assertThat(operation.get("tags")).asList().singleElement().asString().doesNotContain("-controller");

        Map<String, Map<String, Object>> responses = docs.read("$.paths['" + path + "']." + method + ".responses");
        assertThat(responses.keySet()).containsExactlyInAnyOrderElementsOf(statuses);
        Map<String, Map<String, Object>> failures = responses.entrySet().stream()
                .filter(response -> Integer.parseInt(response.getKey()) >= 400)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        assertThat(failures.values().stream()
                        .flatMap(response -> Stream.of(
                                String.valueOf(response.get("description")).split(", ")))
                        .toList())
                .containsExactlyInAnyOrderElementsOf(errorCodes);
        failures.keySet()
                .forEach(status -> assertThat(docs.<String>read("$.paths['" + path + "']." + method + ".responses['"
                                + status + "'].content['application/json'].schema['$ref']"))
                        .isEqualTo(ERROR_SCHEMA));
    }

    static Stream<Arguments> ownedOperations() {
        return Stream.of(
                Arguments.of(
                        "post",
                        "/api/v1/events",
                        List.of("201", "400", "401", "403", "413", "415"),
                        List.of(
                                "VALIDATION_FAILED",
                                "UNAUTHENTICATED",
                                "USER_NOT_FOUND",
                                "CSRF_TOKEN_INVALID",
                                "FILE_TOO_LARGE",
                                "UNSUPPORTED_FILE_TYPE")),
                Arguments.of(
                        "put",
                        "/api/v1/events/{eventId}",
                        List.of("200", "400", "401", "403", "404", "409", "413", "415"),
                        List.of(
                                "VALIDATION_FAILED",
                                "UNAUTHENTICATED",
                                "FORBIDDEN",
                                "CSRF_TOKEN_INVALID",
                                "EVENT_NOT_FOUND",
                                "EVENT_ENDED",
                                "FILE_TOO_LARGE",
                                "UNSUPPORTED_FILE_TYPE")),
                Arguments.of(
                        "get",
                        "/api/v1/host/rsvps",
                        List.of("200", "401", "410", "429"),
                        List.of("HOST_CODE_INVALID", "EVENT_EXPIRED", "TOO_MANY_ATTEMPTS")),
                Arguments.of(
                        "post",
                        "/api/v1/checklist/generate",
                        List.of("200", "400", "401", "403", "429", "502"),
                        List.of(
                                "VALIDATION_FAILED",
                                "UNAUTHENTICATED",
                                "CSRF_TOKEN_INVALID",
                                "TOO_MANY_ATTEMPTS",
                                "AI_GENERATION_FAILED")),
                Arguments.of(
                        "post",
                        "/api/v1/events/{eventId}/checklist/generate",
                        List.of("200", "201", "401", "403", "404", "409", "429", "502"),
                        List.of(
                                "UNAUTHENTICATED",
                                "FORBIDDEN",
                                "CSRF_TOKEN_INVALID",
                                "EVENT_NOT_FOUND",
                                "EVENT_ENDED",
                                "TOO_MANY_ATTEMPTS",
                                "AI_GENERATION_FAILED")),
                Arguments.of(
                        "get", "/api/v1/users/me", List.of("200", "401"), List.of("UNAUTHENTICATED", "USER_NOT_FOUND")),
                Arguments.of(
                        "put",
                        "/api/v1/users/me",
                        List.of("200", "400", "401", "403"),
                        List.of("VALIDATION_FAILED", "UNAUTHENTICATED", "USER_NOT_FOUND", "CSRF_TOKEN_INVALID")),
                Arguments.of(
                        "delete",
                        "/api/v1/users/me",
                        List.of("204", "401", "403", "502"),
                        List.of("UNAUTHENTICATED", "CSRF_TOKEN_INVALID", "WITHDRAWAL_FAILED")),
                Arguments.of("get", "/api/v1/auth/login/kakao", List.of("302"), List.of()),
                Arguments.of("post", "/api/v1/auth/logout", List.of("204", "403"), List.of("CSRF_TOKEN_INVALID")));
    }

    @Test
    void 만든_뒤의_AI_생성은_두_성공_코드의_뜻을_적는다() {
        String responses = "$.paths['/api/v1/events/{eventId}/checklist/generate'].post.responses";

        assertThat(docs.<String>read(responses + "['201'].description")).contains("새로");
        assertThat(docs.<String>read(responses + "['200'].description")).contains("저장된");
        assertThat(docs.<Map<String, Map<String, Map<String, String>>>>read(responses + "['201'].content")
                        .values())
                .singleElement()
                .satisfies(media -> assertThat(media.get("schema").get("$ref")).endsWith("/ChecklistResponse"));
    }

    @Test
    void 회원_API에는_세션_인증을_표시하고_로그인_없이_부르는_API에는_표시하지_않는다() {
        for (String operation : List.of(
                "['/api/v1/events/{eventId}'].put",
                "['/api/v1/checklist/generate'].post",
                "['/api/v1/events/{eventId}/checklist/generate'].post",
                "['/api/v1/users/me'].get",
                "['/api/v1/users/me'].put",
                "['/api/v1/users/me'].delete",
                "['/api/v1/auth/logout'].post")) {
            assertThat(docs.<List<Map<String, Object>>>read("$.paths" + operation + ".security"))
                    .as(operation)
                    .singleElement()
                    .satisfies(requirement -> assertThat(requirement).containsKey("session"));
        }
        for (String operation :
                List.of("['/api/v1/events'].post", "['/api/v1/host/rsvps'].get", "['/api/v1/auth/login/kakao'].get")) {
            assertThat(docs.<Map<String, Object>>read("$.paths" + operation))
                    .as(operation)
                    .doesNotContainKey("security");
        }
    }

    @Test
    void 관리_코드_헤더는_필수로_표시한다() {
        List<Map<String, Object>> parameters = docs.read("$.paths['/api/v1/host/rsvps'].get.parameters");

        assertThat(parameters)
                .singleElement()
                .satisfies(parameter -> assertThat(parameter)
                        .containsEntry("name", "X-Host-Code")
                        .containsEntry("in", "header")
                        .containsEntry("required", true));
    }

    @Test
    void 다른_담당의_API도_빠지지_않고_나온다() {
        Map<String, Map<String, Object>> paths = docs.read("$.paths");

        assertThat(paths.values().stream().mapToInt(Map::size).sum()).isEqualTo(25);
        assertThat(paths)
                .containsKeys(
                        "/api/v1/invitations/{shareCode}",
                        "/api/v1/images",
                        "/api/v1/events/{eventId}/checklist/items",
                        "/api/v1/events/{eventId}/reminder");
    }
}
