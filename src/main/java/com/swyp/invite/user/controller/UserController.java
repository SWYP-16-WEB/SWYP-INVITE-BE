package com.swyp.invite.user.controller;

import com.swyp.invite.global.docs.ApiErrors;
import com.swyp.invite.global.error.ErrorCode;
import com.swyp.invite.global.security.LoginUser;
import com.swyp.invite.user.dto.UserProfileResponse;
import com.swyp.invite.user.dto.UserProfileUpdateRequest;
import com.swyp.invite.user.service.UserService;
import com.swyp.invite.user.service.UserWithdrawalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.authentication.logout.CookieClearingLogoutHandler;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "회원")
@SecurityRequirement(name = "session")
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserWithdrawalService userWithdrawalService;

    @Operation(summary = "내 정보 조회", description = "값이 없는 항목도 빼지 않고 null로 줌. profileImageUrl은 카카오 프로필 사진의 주소")
    @ApiErrors({ErrorCode.UNAUTHENTICATED, ErrorCode.USER_NOT_FOUND})
    @GetMapping
    public UserProfileResponse getProfile(@AuthenticationPrincipal LoginUser loginUser) {
        return userService.getProfile(loginUser.userId());
    }

    @Operation(summary = "내 정보 수정", description = "이름, 이메일, 정산정보를 항상 함께 보냄. 보내지 않은 선택 값은 지워짐")
    @ApiErrors({
        ErrorCode.VALIDATION_FAILED,
        ErrorCode.UNAUTHENTICATED,
        ErrorCode.USER_NOT_FOUND,
        ErrorCode.CSRF_TOKEN_INVALID
    })
    @PutMapping
    public UserProfileResponse updateProfile(
            @AuthenticationPrincipal LoginUser loginUser, @Valid @RequestBody UserProfileUpdateRequest request) {
        return userService.updateProfile(loginUser.userId(), request);
    }

    @Operation(summary = "회원 탈퇴", description = "만든 이벤트와 응답, 체크리스트, 사진이 함께 지워지고 로그아웃됨. 502를 받으면 회원이 남아 있으므로 다시 요청하면 됨")
    @ApiErrors({ErrorCode.UNAUTHENTICATED, ErrorCode.CSRF_TOKEN_INVALID, ErrorCode.WITHDRAWAL_FAILED})
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(
            @AuthenticationPrincipal LoginUser loginUser, HttpServletRequest request, HttpServletResponse response) {
        userWithdrawalService.withdraw(loginUser.userId());
        new SecurityContextLogoutHandler().logout(request, response, null);
        new CookieClearingLogoutHandler("JSESSIONID").logout(request, response, null);
    }
}
