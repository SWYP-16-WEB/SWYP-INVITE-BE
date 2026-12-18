package com.swyp.invite.image.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteMarkerEntry;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningResponse;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsRequest;
import software.amazon.awssdk.services.s3.model.ListObjectVersionsResponse;
import software.amazon.awssdk.services.s3.model.ObjectVersion;
import software.amazon.awssdk.services.s3.model.S3Exception;

@ExtendWith(OutputCaptureExtension.class)
class S3PhotoDeletionServiceTest {
    private static final String BUCKET = "invite-images";
    private static final String KEY = "invitations/01234567-89ab-cdef-0123-456789abcdef.jpg";
    private static final String URL = "https://invite-images.s3.ap-northeast-2.amazonaws.com/" + KEY;
    private final S3Client s3 = mock(S3Client.class);
    private final S3PhotoDeletionService service = new S3PhotoDeletionService(s3, BUCKET, "ap-northeast-2");

    @BeforeEach
    void setUp() {
        given(s3.getBucketVersioning(any(GetBucketVersioningRequest.class)))
                .willReturn(GetBucketVersioningResponse.builder().build());
        given(s3.deleteObject(any(DeleteObjectRequest.class)))
                .willReturn(DeleteObjectResponse.builder().build());
    }

    @Test
    void 버전_관리_없는_버킷의_정확한_사진만_삭제한다() {
        service.delete(URL);
        verify(s3)
                .deleteObject(
                        DeleteObjectRequest.builder().bucket(BUCKET).key(KEY).build());
    }

    @Test
    void path_style과_다른_리전_호스트도_설정한_버킷과_키로_삭제한다() {
        service.delete("https://s3.ap-northeast-2.amazonaws.com/" + BUCKET + "/" + KEY);
        service.delete("https://invite-images.s3.amazonaws.com/" + KEY);
        service.delete("https://invite-images.s3.us-east-1.amazonaws.com/" + KEY);
        service.delete("https://s3.us-east-1.amazonaws.com/" + BUCKET + "/" + KEY);
        verify(s3, times(4))
                .deleteObject(
                        DeleteObjectRequest.builder().bucket(BUCKET).key(KEY).build());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "https://picsum.photos/seed/a/600/400",
                "http://example.com/photo.jpg?token=secret",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com.evil.com/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg",
                ""
            })
    void S3가_아닌_주소는_AWS를_부르지_않고_건너뛴다(String url, CapturedOutput output) {
        clearInvocations(s3);
        service.delete(url);
        verifyNoInteractions(s3);
        assertThat(output).doesNotContain("secret");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "https://other.s3.ap-northeast-2.amazonaws.com/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg?X-Amz-Signature=secret",
                "https://old-images.s3.us-west-2.amazonaws.com/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg",
                "https://s3.ap-northeast-2.amazonaws.com/other/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg"
            })
    void 설정과_다른_버킷의_주소는_삭제하지_않고_버킷과_키를_WARN으로_남긴다(String url, CapturedOutput output) {
        clearInvocations(s3);
        service.delete(url);
        verifyNoInteractions(s3);
        assertThat(output)
                .contains("WARN")
                .contains("not the configured bucket")
                .contains("host=" + URI.create(url).getHost())
                .contains("invitations/01234567-89ab-cdef-0123-456789abcdef.jpg")
                .doesNotContain("secret");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://invite-images.s3.ap-northeast-2.amazonaws.com/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com/other/01234567-89ab-cdef-0123-456789abcdef.jpg",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com/invitations/not-a-uuid.jpg",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com/invitations/%2e%2e/secret.jpg",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg?x=1",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg#x",
                "https://user@invite-images.s3.ap-northeast-2.amazonaws.com/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com:443/invitations/01234567-89ab-cdef-0123-456789abcdef.jpg",
                "https://invite-images.s3.ap-northeast-2.amazonaws.com/invitations/%zz.jpg",
                "not a URL"
            })
    void 설정한_버킷의_업로드_사진_형식이_아니거나_해석할_수_없는_주소는_AWS_호출_전에_거부한다(String url) {
        clearInvocations(s3);
        assertThatThrownBy(() -> service.delete(url)).isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(s3);
    }

    @Test
    void 버킷_설정이_비어_있으면_S3_주소는_실패하고_외부_주소는_건너뛴다() {
        S3PhotoDeletionService unset = new S3PhotoDeletionService(s3, "", "ap-northeast-2");
        clearInvocations(s3);
        assertThatThrownBy(() -> unset.delete(URL)).isInstanceOf(IllegalStateException.class);
        unset.delete("https://picsum.photos/seed/a/600/400");
        verifyNoInteractions(s3);
    }

    @Test
    void S3_실패를_성공으로_처리하지_않는다() {
        given(s3.deleteObject(any(DeleteObjectRequest.class)))
                .willThrow(S3Exception.builder().statusCode(403).build());
        assertThatThrownBy(() -> service.delete(URL)).isInstanceOf(S3Exception.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Enabled", "Suspended"})
    void 과거_버전과_삭제마커를_페이지마다_모아_삭제하고_잔여를_확인한다(String status) {
        versioning(status);
        given(s3.listObjectVersions(any(ListObjectVersionsRequest.class)))
                .willReturn(
                        ListObjectVersionsResponse.builder()
                                .isTruncated(true)
                                .nextKeyMarker(KEY)
                                .nextVersionIdMarker("v1")
                                .versions(ObjectVersion.builder()
                                        .key(KEY)
                                        .versionId("v1")
                                        .build())
                                .build(),
                        ListObjectVersionsResponse.builder()
                                .isTruncated(false)
                                .versions(ObjectVersion.builder()
                                        .key(KEY)
                                        .versionId("v2")
                                        .build())
                                .deleteMarkers(DeleteMarkerEntry.builder()
                                        .key(KEY)
                                        .versionId("marker")
                                        .build())
                                .build(),
                        ListObjectVersionsResponse.builder().isTruncated(false).build());
        service.delete(URL);
        for (String version : new String[] {"v1", "v2", "marker"}) {
            verify(s3)
                    .deleteObject(DeleteObjectRequest.builder()
                            .bucket(BUCKET)
                            .key(KEY)
                            .versionId(version)
                            .build());
        }
        verify(s3)
                .listObjectVersions(ListObjectVersionsRequest.builder()
                        .bucket(BUCKET)
                        .prefix(KEY)
                        .keyMarker(KEY)
                        .versionIdMarker("v1")
                        .build());
    }

    @Test
    void 이미_없거나_prefix만_같은_다른_키이면_삭제하지_않는다() {
        versioning("Enabled");
        given(s3.listObjectVersions(any(ListObjectVersionsRequest.class)))
                .willReturn(ListObjectVersionsResponse.builder()
                        .isTruncated(false)
                        .versions(ObjectVersion.builder()
                                .key(KEY + ".other")
                                .versionId("other")
                                .build())
                        .build());
        service.delete(URL);
        verify(s3, never()).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    void 삭제_뒤_버전이_남으면_실패로_남긴다() {
        versioning("Enabled");
        given(s3.listObjectVersions(any(ListObjectVersionsRequest.class)))
                .willReturn(ListObjectVersionsResponse.builder()
                        .isTruncated(false)
                        .versions(
                                ObjectVersion.builder().key(KEY).versionId("v1").build())
                        .build());
        assertThatThrownBy(() -> service.delete(URL)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 페이지_표시가_잘못되면_무한반복하지_않고_실패한다() {
        versioning("Enabled");
        given(s3.listObjectVersions(any(ListObjectVersionsRequest.class)))
                .willReturn(
                        ListObjectVersionsResponse.builder().isTruncated(true).build());
        assertThatThrownBy(() -> service.delete(URL)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 일반_삭제가_삭제마커만_생성했으면_완료로_보지_않는다() {
        given(s3.deleteObject(any(DeleteObjectRequest.class)))
                .willReturn(DeleteObjectResponse.builder().deleteMarker(true).build());
        assertThatThrownBy(() -> service.delete(URL)).isInstanceOf(IllegalStateException.class);
    }

    private void versioning(String status) {
        given(s3.getBucketVersioning(any(GetBucketVersioningRequest.class)))
                .willReturn(GetBucketVersioningResponse.builder().status(status).build());
    }
}
