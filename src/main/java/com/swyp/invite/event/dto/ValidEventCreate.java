package com.swyp.invite.event.dto;

import com.swyp.invite.event.entity.EventType;
import com.swyp.invite.global.TimeConfig;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = ValidEventCreate.Validator.class)
public @interface ValidEventCreate {

    String message() default "";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<ValidEventCreate, EventCreateRequest> {

        private final Clock clock;

        public Validator(Clock clock) {
            this.clock = clock;
        }

        @Override
        public boolean isValid(EventCreateRequest request, ConstraintValidatorContext context) {
            context.disableDefaultConstraintViolation();
            Instant now = clock.instant();
            OffsetDateTime eventAt = request.eventAt();
            OffsetDateTime reminderAt =
                    request.reminder() == null ? null : request.reminder().reminderAt();
            boolean valid = true;
            if (request.eventType() == EventType.CUSTOM && request.customEventType() == null) {
                context.buildConstraintViolationWithTemplate("모임 유형을 입력해 주세요")
                        .addPropertyNode("customEventType")
                        .addConstraintViolation();
                valid = false;
            }
            if (eventAt != null && !eventAt.toInstant().isAfter(now)) {
                context.buildConstraintViolationWithTemplate("일시는 지금보다 뒤여야 합니다")
                        .addPropertyNode("eventAt")
                        .addConstraintViolation();
                valid = false;
            }
            if (request.rsvpDeadline() != null
                    && request.rsvpDeadline().isBefore(LocalDate.ofInstant(now, TimeConfig.KST))) {
                context.buildConstraintViolationWithTemplate("응답 마감일은 오늘부터 고를 수 있습니다")
                        .addPropertyNode("rsvpDeadline")
                        .addConstraintViolation();
                valid = false;
            }
            if (reminderAt != null
                    && (!reminderAt.toInstant().isAfter(now) || (eventAt != null && !reminderAt.isBefore(eventAt)))) {
                context.buildConstraintViolationWithTemplate("리마인드 시각은 지금보다 뒤이고 모임 일시보다 앞이어야 합니다")
                        .addPropertyNode("reminder")
                        .addPropertyNode("reminderAt")
                        .addConstraintViolation();
                valid = false;
            }
            return valid;
        }
    }
}
