package com.swyp.invite.reminder.config;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.mail.ses")
public record SesMailProperties(
        @NotBlank String region, @NotBlank @Email String fromEmail) {}
