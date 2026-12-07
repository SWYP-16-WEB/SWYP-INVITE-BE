package com.swyp.invite.user.controller;

import com.swyp.invite.global.security.LoginUser;
import com.swyp.invite.user.dto.UserProfileResponse;
import com.swyp.invite.user.dto.UserProfileUpdateRequest;
import com.swyp.invite.user.service.UserService;
import com.swyp.invite.user.service.UserWithdrawalService;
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

@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserWithdrawalService userWithdrawalService;

    @GetMapping
    public UserProfileResponse getProfile(@AuthenticationPrincipal LoginUser loginUser) {
        return userService.getProfile(loginUser.userId());
    }

    @PutMapping
    public UserProfileResponse updateProfile(
            @AuthenticationPrincipal LoginUser loginUser, @Valid @RequestBody UserProfileUpdateRequest request) {
        return userService.updateProfile(loginUser.userId(), request);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(
            @AuthenticationPrincipal LoginUser loginUser, HttpServletRequest request, HttpServletResponse response) {
        userWithdrawalService.withdraw(loginUser.userId());
        new SecurityContextLogoutHandler().logout(request, response, null);
        new CookieClearingLogoutHandler("JSESSIONID").logout(request, response, null);
    }
}
