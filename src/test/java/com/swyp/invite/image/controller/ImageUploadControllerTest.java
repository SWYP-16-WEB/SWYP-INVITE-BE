package com.swyp.invite.image.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.invite.global.security.SecurityConfig;
import com.swyp.invite.image.service.ImageUploadService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@WebMvcTest(controllers = ImageUploadController.class, properties = "S3_BUCKET=invite-test-images")
@Import({SecurityConfig.class, ImageUploadService.class, ImageUploadControllerTest.TestS3Configuration.class})
class ImageUploadControllerTest {

    @Autowired
    private MockMvc mvc;

    @ParameterizedTest
    @ValueSource(strings = {"jpeg", "png"})
    void 비회원은_오_메비바이트까지_업로드_주소를_받는다(String format) throws Exception {
        String extension = "jpeg".equals(format) ? "jpg" : "png";

        issue("image/" + format, "5242880")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.photoKey").value(matchesPattern("invitations/[a-f0-9-]{36}\\." + extension)))
                .andExpect(jsonPath("$.uploadUrl").value(containsString("X-Amz-Expires=300")))
                .andExpect(jsonPath("$.uploadUrl").value(containsString("content-type")))
                .andExpect(jsonPath("$.photoUrl").value(not(containsString("?"))));
    }

    @Test
    void 크기_한도를_넘으면_413을_준다() throws Exception {
        issue("image/jpeg", "5242881")
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/heic", "image/webp"})
    void 지원하지_않는_형식이면_415를_준다(String contentType) throws Exception {
        issue(contentType, "1024")
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_FILE_TYPE"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "1.5", "null"})
    void 잘못된_파일_크기는_400을_준다(String size) throws Exception {
        issue("image/jpeg", size)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    private ResultActions issue(String contentType, String size) throws Exception {
        return mvc.perform(
                post("/api/v1/images").contentType(MediaType.APPLICATION_JSON).content("""
                        {"contentType":"%s","size":%s}
                        """.formatted(
                                contentType, size)));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestS3Configuration {

        @Bean
        S3Presigner s3Presigner() {
            return S3Presigner.builder()
                    .region(Region.AP_NORTHEAST_2)
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create("test-access-key", "test-secret-key")))
                    .build();
        }
    }
}
