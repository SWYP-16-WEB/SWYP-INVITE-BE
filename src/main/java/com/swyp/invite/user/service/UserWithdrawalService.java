package com.swyp.invite.user.service;

import com.swyp.invite.event.repository.EventRepository;
import com.swyp.invite.global.error.ApiException;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.image.service.PhotoRemover;
import com.swyp.invite.user.entity.User;
import com.swyp.invite.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserWithdrawalService {

    private final UserRepository userRepository;
    private final EventRepository eventRepository;
    private final PhotoRemover photoRemover;
    private final KakaoUnlinkClient kakaoUnlinkClient;

    public void withdraw(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
        try {
            kakaoUnlinkClient.requireAdminKey();
            eventRepository.findPhotoUrlsByHostUserId(userId).forEach(photoRemover::delete);
            kakaoUnlinkClient.unlink(user.getKakaoId());
        } catch (RuntimeException e) {
            log.warn("회원 탈퇴를 끝내지 못함: {}", e.getClass().getName());
            throw new ApiException(ErrorCode.WITHDRAWAL_FAILED);
        }
        userRepository.deleteById(userId);
    }
}
