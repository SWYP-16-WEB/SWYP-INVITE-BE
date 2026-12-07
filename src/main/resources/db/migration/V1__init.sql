CREATE TABLE users (
    id BIGINT NOT NULL AUTO_INCREMENT,
    kakao_id VARCHAR(64) NOT NULL,
    nickname VARCHAR(30) NOT NULL,
    email VARCHAR(512) NULL,
    settlement_info VARCHAR(512) NULL,
    profile_image_url VARCHAR(500) NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_users_kakao_id UNIQUE (kakao_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE events (
    id BIGINT NOT NULL AUTO_INCREMENT,
    host_user_id BIGINT NULL,
    host_code_hash VARCHAR(64) NULL,
    share_code VARCHAR(64) NOT NULL,
    event_type VARCHAR(30) NOT NULL,
    event_type_custom VARCHAR(30) NULL,
    title VARCHAR(50) NOT NULL,
    event_at DATETIME NOT NULL,
    place VARCHAR(50) NOT NULL,
    rsvp_deadline DATE NULL,
    photo_url VARCHAR(500) NULL,
    fee INT NULL,
    settlement_info VARCHAR(512) NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    edited_at DATETIME NULL,
    checklist_generation_count INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_events_host_code_hash UNIQUE (host_code_hash),
    CONSTRAINT uk_events_share_code UNIQUE (share_code),
    CONSTRAINT uk_events_photo_url UNIQUE (photo_url),
    CONSTRAINT fk_events_host_user_id FOREIGN KEY (host_user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_events_fee CHECK (fee BETWEEN 1 AND 9999999),
    CONSTRAINT ck_events_one_host CHECK ((host_user_id IS NULL) <> (host_code_hash IS NULL))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE checklist_items (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    content VARCHAR(200) NOT NULL,
    memo VARCHAR(200) NULL,
    purchase_url VARCHAR(2000) NULL,
    is_done BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_checklist_items_event_id FOREIGN KEY (event_id) REFERENCES events (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE rsvps (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    name VARCHAR(30) NOT NULL,
    attendance VARCHAR(20) NOT NULL,
    email VARCHAR(512) NULL,
    reminder_status VARCHAR(20) NULL,
    created_at DATETIME NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_rsvps_event_id FOREIGN KEY (event_id) REFERENCES events (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE reminders (
    id BIGINT NOT NULL AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    remind_at DATETIME NOT NULL,
    status VARCHAR(20) NOT NULL,
    title VARCHAR(50) NOT NULL,
    message VARCHAR(500) NOT NULL,
    dispatch_started_at DATETIME NULL,
    target_count INT NULL,
    dispatch_result VARCHAR(30) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_reminders_event_id UNIQUE (event_id),
    CONSTRAINT ck_reminders_status CHECK (status IN ('PENDING', 'SENT')),
    CONSTRAINT ck_reminders_target_count CHECK (target_count >= 0),
    CONSTRAINT ck_reminders_dispatch_result CHECK (dispatch_result IN ('PROCESSED', 'NO_TARGETS', 'EVENT_STARTED')),
    INDEX ix_reminders_dispatch (status, dispatch_started_at, remind_at),
    CONSTRAINT fk_reminders_event_id FOREIGN KEY (event_id) REFERENCES events (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

CREATE TABLE reminder_deliveries (
    id BIGINT NOT NULL AUTO_INCREMENT,
    reminder_id BIGINT NOT NULL,
    rsvp_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME NULL,
    last_attempt_at DATETIME NULL,
    ses_message_id VARCHAR(255) NULL,
    failure_code VARCHAR(30) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_reminder_deliveries_target UNIQUE (reminder_id, rsvp_id),
    CONSTRAINT fk_deliveries_reminder FOREIGN KEY (reminder_id) REFERENCES reminders (id) ON DELETE CASCADE,
    CONSTRAINT fk_deliveries_rsvp FOREIGN KEY (rsvp_id) REFERENCES rsvps (id) ON DELETE CASCADE,
    CONSTRAINT ck_deliveries_status CHECK (status IN ('PENDING', 'SENDING', 'SENT', 'FAILED')),
    CONSTRAINT ck_deliveries_attempt_count CHECK (attempt_count BETWEEN 0 AND 2),
    CONSTRAINT ck_deliveries_failure_code CHECK (failure_code IN ('SEND_FAILED', 'EVENT_STARTED', 'LEASE_EXPIRED')),
    INDEX ix_deliveries_due (status, next_attempt_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;
