package com.swyp.invite.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.swyp.invite.checklist.entity.ChecklistItem;
import com.swyp.invite.event.entity.Event;
import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.EntityTestSupport;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.image.service.PhotoRemover;
import com.swyp.invite.image.service.S3PhotoDeletionService;
import com.swyp.invite.reminder.entity.Reminder;
import com.swyp.invite.rsvp.entity.Attendance;
import com.swyp.invite.rsvp.entity.Rsvp;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningResponse;

class UserWithdrawalServiceTest extends EntityTestSupport {

    private static final String PHOTO_A = "https://test-bucket.s3.ap-northeast-2.amazonaws.com/invitations/a.jpg";

    private static final String PHOTO_B = "https://test-bucket.s3.ap-northeast-2.amazonaws.com/invitations/b.jpg";

    @Autowired
    private UserWithdrawalService service;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EventRepository eventRepository;

    @MockitoBean
    private PhotoRemover photoRemover;

    @MockitoBean
    private KakaoUnlinkClient kakaoUnlinkClient;

    private User user;

    @BeforeEach
    void setUp() {
        user = persist(new User("1001", "모임장"));
        Event withPhoto = persist(memberEvent(user, "event-a").photoUrl(PHOTO_A).build());
        persist(memberEvent(user, "event-b").photoUrl(PHOTO_B).build());
        persist(memberEvent(user, "event-c").build());
        persist(new ChecklistItem(withPhoto, "케이크", null, null));
        persist(new Rsvp(withPhoto, "응답자", Attendance.ATTENDING, null, null));
        persist(new Reminder(withPhoto, LocalDateTime.of(2026, 12, 24, 10, 0), "제목", "본문"));
        em.flush();
    }

    @Test
    void 사진을_지우고_카카오_연결을_끊은_뒤_회원과_그_회원의_데이터를_지운다() {
        service.withdraw(user.getId());
        em.flush();

        InOrder order = inOrder(photoRemover, kakaoUnlinkClient);
        order.verify(photoRemover).delete(PHOTO_A);
        order.verify(photoRemover).delete(PHOTO_B);
        order.verify(kakaoUnlinkClient).unlink("1001");
        assertThat(count("users")).isZero();
        assertThat(count("events")).isZero();
        assertThat(count("checklist_items")).isZero();
        assertThat(count("rsvps")).isZero();
        assertThat(count("reminders")).isZero();
    }

    @Test
    void 외부_주소와_다른_버킷_사진이_섞여도_설정한_버킷_사진만_지우고_탈퇴를_끝낸다() {
        String key = "invitations/01234567-89ab-cdef-0123-456789abcdef.jpg";
        persist(memberEvent(user, "event-d")
                .photoUrl("https://picsum.photos/seed/d/600/400")
                .build());
        persist(memberEvent(user, "event-e")
                .photoUrl("https://invite-images.s3.ap-northeast-2.amazonaws.com/" + key)
                .build());
        em.flush();
        S3Client s3 = mock(S3Client.class);
        given(s3.getBucketVersioning(any(GetBucketVersioningRequest.class)))
                .willReturn(GetBucketVersioningResponse.builder().build());
        given(s3.deleteObject(any(DeleteObjectRequest.class)))
                .willReturn(DeleteObjectResponse.builder().build());
        UserWithdrawalService realPhotos = new UserWithdrawalService(
                userRepository,
                eventRepository,
                new PhotoRemover(new S3PhotoDeletionService(s3, "invite-images", "ap-northeast-2")),
                kakaoUnlinkClient);

        realPhotos.withdraw(user.getId());
        em.flush();

        verify(s3, org.mockito.Mockito.times(1)).deleteObject(any(DeleteObjectRequest.class));
        verify(s3)
                .deleteObject(DeleteObjectRequest.builder()
                        .bucket("invite-images")
                        .key(key)
                        .build());
        verify(kakaoUnlinkClient).unlink("1001");
        assertThat(count("users")).isZero();
        assertThat(count("events")).isZero();
    }

    @Test
    void 다른_회원과_라이트_호스트의_이벤트는_남는다() {
        User other = persist(new User("1002", "다른 회원"));
        persist(memberEvent(other, "other-event").build());
        persist(lightEvent("light-event").build());
        em.flush();

        service.withdraw(user.getId());
        em.flush();

        assertThat(count("users")).isEqualTo(1);
        assertThat(count("events")).isEqualTo(2);
    }

    @Test
    void 사진_삭제가_실패하면_WITHDRAWAL_FAILED이고_카카오를_부르지_않으며_회원이_남는다() {
        doThrow(new IllegalStateException("S3 failure")).when(photoRemover).delete(PHOTO_A);

        assertFailed();
        verify(kakaoUnlinkClient, never()).unlink(anyString());
        assertThat(count("users")).isEqualTo(1);
        assertThat(count("events")).isEqualTo(3);
    }

    @Test
    void 어드민_키가_없으면_사진을_지우기_전에_멈춘다() {
        doThrow(new IllegalStateException("Kakao admin key is not set"))
                .when(kakaoUnlinkClient)
                .requireAdminKey();

        assertFailed();
        verifyNoInteractions(photoRemover);
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void 카카오_연결_해제가_실패하면_WITHDRAWAL_FAILED이고_회원이_남는다() {
        doThrow(new IllegalStateException("Kakao failure"))
                .when(kakaoUnlinkClient)
                .unlink(anyString());

        assertFailed();
        assertThat(count("users")).isEqualTo(1);
    }

    @Test
    void 실패한_뒤_다시_요청하면_처음부터_다시_지우고_끝낸다() {
        doThrow(new IllegalStateException("Kakao failure"))
                .doNothing()
                .when(kakaoUnlinkClient)
                .unlink(anyString());
        assertFailed();

        service.withdraw(user.getId());
        em.flush();

        verify(photoRemover, org.mockito.Mockito.times(2)).delete(PHOTO_A);
        assertThat(count("users")).isZero();
    }

    @Test
    void 없는_회원이면_USER_NOT_FOUND다() {
        assertThatThrownBy(() -> service.withdraw(999_999L))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
        verifyNoInteractions(photoRemover, kakaoUnlinkClient);
    }

    private void assertFailed() {
        assertThatThrownBy(() -> service.withdraw(user.getId()))
                .isInstanceOfSatisfying(
                        ApiException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.WITHDRAWAL_FAILED));
    }
}
