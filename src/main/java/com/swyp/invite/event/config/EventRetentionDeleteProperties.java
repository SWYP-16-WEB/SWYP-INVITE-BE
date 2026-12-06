package com.swyp.invite.event.config;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.event.retention-delete")
public record EventRetentionDeleteProperties(
        @NotBlank String bucket, @NotBlank String region) {}
