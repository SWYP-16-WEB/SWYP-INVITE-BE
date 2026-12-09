package com.swyp.invite.global.docs;

import com.swyp.invite.global.error.ApiErrorResponse;
import com.swyp.invite.global.error.ErrorCode;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.Arrays;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OpenApiConfig {

    private static final String SESSION = "session";
    private static final String LOGIN_TAG = "로그인";

    @Bean
    OpenAPI openApi() {
        Components components = new Components()
                .addSecuritySchemes(
                        SESSION,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name("JSESSIONID")
                                .description(
                                        "카카오 로그인으로 받는 세션 쿠키. 값을 바꾸는 요청에는 XSRF-TOKEN 쿠키의 값을 X-XSRF-TOKEN 헤더에 실어야 함"));
        ModelConverters.getInstance(true).readAll(ApiErrorResponse.class).forEach(components::addSchemas);
        return new OpenAPI()
                .info(
                        new Info()
                                .title("모임집(Zip) API")
                                .version("v1")
                                .description(
                                        "실패한 요청은 code, message, errors를 담은 본문으로 답함. 화면은 code를 보고 문구를 정하고, 입력 오류는 errors에서 걸린 항목을 봄"))
                .components(components);
    }

    @Bean
    OperationCustomizer apiErrors() {
        return (operation, handler) -> {
            ApiErrors errors = handler.getMethodAnnotation(ApiErrors.class);
            if (errors != null) {
                Arrays.stream(errors.value())
                        .collect(Collectors.groupingBy(
                                ErrorCode::getStatus,
                                TreeMap::new,
                                Collectors.mapping(Enum::name, Collectors.joining(", "))))
                        .forEach((status, codes) ->
                                operation.getResponses().addApiResponse(String.valueOf(status), failure(codes)));
            }
            return operation;
        };
    }

    @Bean
    OpenApiCustomizer loginPaths() {
        return openApi -> openApi.path(
                        "/api/v1/auth/login/kakao",
                        new PathItem()
                                .get(new Operation()
                                        .addTagsItem(LOGIN_TAG)
                                        .summary("카카오 로그인 시작")
                                        .description("요청을 보내는 주소가 아니라 브라우저를 이동시키는 주소. 로그인이 끝나면 세션 쿠키를 내려주고 화면의 "
                                                + "/login/callback으로 보냄. 실패하면 화면의 /login?error=KAKAO_AUTH_FAILED로 보냄")
                                        .responses(new ApiResponses()
                                                .addApiResponse(
                                                        "302", new ApiResponse().description("카카오 로그인 화면으로 보냄")))))
                .path(
                        "/api/v1/auth/logout",
                        new PathItem()
                                .post(new Operation()
                                        .addTagsItem(LOGIN_TAG)
                                        .summary("로그아웃")
                                        .addSecurityItem(new SecurityRequirement().addList(SESSION))
                                        .responses(new ApiResponses()
                                                .addApiResponse("204", new ApiResponse().description("세션과 세션 쿠키를 지움"))
                                                .addApiResponse("403", failure(ErrorCode.CSRF_TOKEN_INVALID.name())))));
    }

    private static ApiResponse failure(String codes) {
        return new ApiResponse()
                .description(codes)
                .content(new Content()
                        .addMediaType(
                                "application/json",
                                new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiErrorResponse"))));
    }
}
