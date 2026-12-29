package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/** An interview for one application, held as an event on the organiser's Google Calendar. */
@Entity
@Table(name = "interview")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Interview extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Column(nullable = false, length = 200)
    private String title;

    /** INT-40: the in person interview or the HR round; null when it has no named round. */
    @Enumerated(EnumType.STRING)
    @Column(name = "interview_round", length = 20)
    private InterviewRound round;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone;

    /** Comma-separated, lower-case. */
    @Column(name = "interviewer_emails", length = 2600)
    private String interviewerEmails;

    @Column(columnDefinition = "TEXT")
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InterviewStatus status;

    @Column(name = "meet_link", length = 500)
    private String meetLink;

    @Column(name = "calendar_event_id", length = 255)
    private String calendarEventId;

    @Column(name = "calendar_link", length = 1000)
    private String calendarLink;

    @Column(name = "organizer_email", nullable = false, length = 254)
    private String organizerEmail;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    /** INT-48: the recording's share link (e.g. Fathom); staff only. */
    @Column(name = "recording_url", length = 1000)
    private String recordingUrl;

    @Column(columnDefinition = "MEDIUMTEXT")
    private String transcript;

    /** INT-55: found in the connected account's Google Calendar, not booked here. */
    @Column(name = "from_calendar", nullable = false)
    private boolean fromCalendar;

    /** INT-55: accepted, declined, tentative or needsAction: the candidate's answer to the calendar invitation; null: not known. */
    @Column(name = "candidate_reply", length = 20)
    private String candidateReply;

    /** INT-55: who joined the Google Meet and for how long, as Google recorded it; null: not known (yet). */
    @Column(length = 1000)
    private String joined;

    public static final String NOBODY_JOINED = "Nobody joined the Google Meet";

    public boolean nobodyJoined() {
        return NOBODY_JOINED.equals(joined);
    }

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }

    public List<String> interviewers() {
        if (interviewerEmails == null || interviewerEmails.isBlank()) {
            return List.of();
        }
        return Arrays.stream(interviewerEmails.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
    }
}
