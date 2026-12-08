package com.swyp.invite.image.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;

class UploadedPhotoVerifierTest {

    private static final String KEY = "invitations/123e4567-e89b-12d3-a456-426614174000.jpg";

    private static final long FIVE_MB = 5L * 1024 * 1024;

    private final S3Client s3 = mock(S3Client.class);

    private final UploadedPhotoVerifier verifier = new UploadedPhotoVerifier(s3, "test-bucket", "ap-northeast-2");

    @Test
    void 올라간_파일을_확인하고_사진_주소를_준다() {
        uploaded(FIVE_MB, "image/jpeg");

        String photoUrl = verifier.verify(KEY);

        assertThat(photoUrl).isEqualTo("https://test-bucket.s3.ap-northeast-2.amazonaws.com/" + KEY);
        ArgumentCaptor<HeadObjectRequest> request = ArgumentCaptor.forClass(HeadObjectRequest.class);
        org.mockito.Mockito.verify(s3).headObject(request.capture());
        assertThat(request.getValue().bucket()).isEqualTo("test-bucket");
        assertThat(request.getValue().key()).isEqualTo(KEY);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "invitations/../secret.jpg",
                "invitations/123e4567-e89b-12d3-a456-426614174000.gif",
                "other/123e4567-e89b-12d3-a456-426614174000.jpg",
                "https://test-bucket.s3.ap-northeast-2.amazonaws.com/invitations/123e4567-e89b-12d3-a456-426614174000.jpg",
                "INVITATIONS/123E4567-E89B-12D3-A456-426614174000.JPG"
            })
    void 서버가_발급한_모양이_아닌_키는_S3를_부르지_않고_photoKey_오류다(String key) {
        assertInvalidKey(key);
        verifyNoInteractions(s3);
    }

    @Test
    void S3에_없는_키는_photoKey_오류다() {
        given(s3.headObject(any(HeadObjectRequest.class)))
                .willThrow(NoSuchKeyException.builder().statusCode(404).build());

        assertInvalidKey(KEY);
    }

    @Test
    void S3의_다른_오류는_그대로_던진다() {
        given(s3.headObject(any(HeadObjectRequest.class)))
                .willThrow(S3Exception.builder().statusCode(403).build());

        assertThatThrownBy(() -> verifier.verify(KEY)).isInstanceOf(S3Exception.class);
    }

    @Test
    void 파일이_5MB를_넘으면_FILE_TOO_LARGE다() {
        uploaded(FIVE_MB + 1, "image/png");

        assertThatThrownBy(() -> verifier.verify(KEY))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.FILE_TOO_LARGE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/gif", "image/heic", "text/html", "application/octet-stream"})
    void 저장된_형식이_jpeg_png_webp가_아니면_UNSUPPORTED_FILE_TYPE이다(String contentType) {
        uploaded(1024, contentType);

        assertThatThrownBy(() -> verifier.verify(KEY))
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNSUPPORTED_FILE_TYPE));
    }

    private void uploaded(long size, String contentType) {
        given(s3.headObject(any(HeadObjectRequest.class)))
                .willReturn(HeadObjectResponse.builder()
                        .contentLength(size)
                        .contentType(contentType)
                        .build());
    }

    private void assertInvalidKey(String key) {
        assertThatThrownBy(() -> verifier.verify(key)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED);
            assertThat(e.getField()).isEqualTo("photoKey");
        });
    }
}
