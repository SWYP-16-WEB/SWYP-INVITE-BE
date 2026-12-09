package com.swyp.invite.image.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.EntityTestSupport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Request;
import software.amazon.awssdk.services.s3.model.ListObjectsV2Response;
import software.amazon.awssdk.services.s3.model.S3Object;

class UnattachedPhotoCleanupJobTest extends EntityTestSupport {

    private static final String BUCKET = "test-bucket";

    private static final String REGION = "ap-northeast-2";

    private static final Instant NOW = Instant.parse("2027-01-10T19:00:00Z");

    private static final Instant OLD = NOW.minus(Duration.ofHours(25));

    @Autowired
    private EventRepository events;

    @Autowired
    private ObjectProvider<UnattachedPhotoCleanupJob> registered;

    private final S3Client s3 = mock(S3Client.class);

    private final PhotoRemover remover = mock(PhotoRemover.class);

    private final Clock clock = mock(Clock.class);

    private final List<ListObjectsV2Request> requests = new ArrayList<>();

    @BeforeEach
    void setUp() {
        given(clock.instant()).willReturn(NOW);
        persist(lightEvent("attached").photoUrl(url(key(0))).build());
        em.flush();
    }

    @Test
    void 이벤트에_붙은_사진은_남기고_붙지_않은_지_하루가_넘은_사진만_지운다() {
        lists(List.of(object(key(0), OLD), object(key(1), OLD)));

        job(500).runOnce();

        verify(remover).delete(url(key(1)));
        verify(remover, never()).delete(url(key(0)));
        assertThat(requests).singleElement().satisfies(request -> {
            assertThat(request.bucket()).isEqualTo(BUCKET);
            assertThat(request.prefix()).isEqualTo("invitations/");
        });
    }

    @Test
    void 올린_지_하루가_안_됐거나_정확히_하루인_사진은_남긴다() {
        lists(List.of(
                object(key(1), NOW.minus(Duration.ofHours(23))),
                object(key(2), NOW.minus(Duration.ofHours(24))),
                object(key(3), NOW.minus(Duration.ofHours(24)).minusSeconds(1)),
                object(key(4), null)));

        job(500).runOnce();

        verify(remover).delete(url(key(3)));
        verify(remover, times(1)).delete(anyString());
    }

    @Test
    void 다른_모양의_주소로_붙어_있는_사진도_남긴다() {
        persist(lightEvent("path-style")
                .photoUrl("https://s3.ap-northeast-2.amazonaws.com/" + BUCKET + "/" + key(5))
                .build());
        em.flush();
        lists(List.of(object(key(5), OLD)));

        job(500).runOnce();

        verifyNoInteractions(remover);
    }

    @Test
    void 목록의_다음_쪽도_이어서_본다() {
        lists(List.of(object(key(0), OLD)), List.of(object(key(1), OLD)));

        job(500).runOnce();

        verify(remover).delete(url(key(1)));
        assertThat(requests).extracting(ListObjectsV2Request::continuationToken).containsExactly(null, "1");
    }

    @Test
    void 하나를_지우지_못해도_나머지를_계속_지운다() {
        lists(List.of(object("invitations/odd key.txt", OLD), object(key(1), OLD), object(key(2), OLD)));
        doThrow(new IllegalArgumentException("Invalid photo key")).when(remover).delete(url("invitations/odd key.txt"));
        doThrow(new IllegalStateException("S3 failure")).when(remover).delete(url(key(1)));

        job(500).runOnce();

        verify(remover).delete(url(key(2)));
    }

    @Test
    void 한_번에_지우는_개수의_상한에_닿으면_멈춘다() {
        lists(List.of(object(key(1), OLD), object(key(2), OLD), object(key(3), OLD)), List.of(object(key(4), OLD)));

        job(2).runOnce();

        verify(remover).delete(url(key(1)));
        verify(remover).delete(url(key(2)));
        verify(remover, times(2)).delete(anyString());
        assertThat(requests).hasSize(1);
    }

    @Test
    void 사진이_붙은_이벤트가_하나도_없으면_아무것도_지우지_않는다() {
        em.createQuery("update Event e set e.photoUrl = null").executeUpdate();
        lists(List.of(object(key(1), OLD)));

        job(500).runOnce();

        verifyNoInteractions(s3, remover);
    }

    @Test
    void 버킷_설정이_없으면_아무것도_하지_않는다() {
        new UnattachedPhotoCleanupJob(s3, "", REGION, remover, events, clock, 500).runOnce();

        verifyNoInteractions(s3, remover);
    }

    @Test
    void 스위치를_켜지_않으면_작업이_등록되지_않는다() {
        assertThat(registered.getIfAvailable()).isNull();
    }

    @Test
    void 매일_새벽_네_시_한국_시간에_돈다() throws Exception {
        Scheduled scheduled =
                UnattachedPhotoCleanupJob.class.getMethod("runOnce").getAnnotation(Scheduled.class);

        assertThat(scheduled.cron()).isEqualTo("0 0 4 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
    }

    private UnattachedPhotoCleanupJob job(int maxDeletions) {
        return new UnattachedPhotoCleanupJob(s3, BUCKET, REGION, remover, events, clock, maxDeletions);
    }

    @SafeVarargs
    private void lists(List<S3Object>... pages) {
        given(s3.listObjectsV2(any(ListObjectsV2Request.class))).willAnswer(invocation -> {
            ListObjectsV2Request request = invocation.getArgument(0);
            requests.add(request);
            int index = request.continuationToken() == null ? 0 : Integer.parseInt(request.continuationToken());
            boolean more = index + 1 < pages.length;
            return ListObjectsV2Response.builder()
                    .contents(pages[index])
                    .isTruncated(more)
                    .nextContinuationToken(more ? String.valueOf(index + 1) : null)
                    .build();
        });
    }

    private static S3Object object(String key, Instant lastModified) {
        return S3Object.builder().key(key).lastModified(lastModified).build();
    }

    private static String key(int number) {
        return "invitations/00000000-0000-0000-0000-%012d.jpg".formatted(number);
    }

    private static String url(String key) {
        return "https://" + BUCKET + ".s3." + REGION + ".amazonaws.com/" + key;
    }
}
