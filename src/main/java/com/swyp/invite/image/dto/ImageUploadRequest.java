package com.swyp.invite.image.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record ImageUploadRequest(
        @NotBlank String contentType, @NotNull @Positive BigDecimal size) {}
