package com.swyp.invite.event.entity;

import com.swyp.invite.global.PiiEncryptionConverter;
import com.swyp.invite.user.entity.User;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Event {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "host_user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User hostUser;

    private String hostCodeHash;

    private String shareCode;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    private EventType eventType;

    private String eventTypeCustom;

    private String title;

    private LocalDateTime eventAt;

    private String place;

    private LocalDate rsvpDeadline;

    private String photoUrl;

    private Integer fee;

    @Convert(converter = PiiEncryptionConverter.class)
    private String settlementInfo;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @UpdateTimestamp
    private LocalDateTime updatedAt;

    private LocalDateTime editedAt;

    private int checklistGenerationCount;

    public void update(
            String title,
            LocalDateTime eventAt,
            String place,
            LocalDate rsvpDeadline,
            Integer fee,
            String settlementInfo,
            String photoUrl,
            LocalDateTime editedAt) {
        this.title = title;
        this.eventAt = eventAt;
        this.place = place;
        this.rsvpDeadline = rsvpDeadline;
        this.fee = fee;
        this.settlementInfo = settlementInfo;
        this.photoUrl = photoUrl;
        this.editedAt = editedAt;
    }

    public void recordChecklistGeneration() {
        checklistGenerationCount++;
    }

    public void clearSettlementInfo() {
        settlementInfo = null;
    }

    @Builder
    private Event(
            User hostUser,
            String hostCodeHash,
            String shareCode,
            EventType eventType,
            String eventTypeCustom,
            String title,
            LocalDateTime eventAt,
            String place,
            LocalDate rsvpDeadline,
            String photoUrl,
            Integer fee,
            String settlementInfo) {
        this.hostUser = hostUser;
        this.hostCodeHash = hostCodeHash;
        this.shareCode = shareCode;
        this.eventType = eventType;
        this.eventTypeCustom = eventTypeCustom;
        this.title = title;
        this.eventAt = eventAt;
        this.place = place;
        this.rsvpDeadline = rsvpDeadline;
        this.photoUrl = photoUrl;
        this.fee = fee;
        this.settlementInfo = settlementInfo;
    }
}
