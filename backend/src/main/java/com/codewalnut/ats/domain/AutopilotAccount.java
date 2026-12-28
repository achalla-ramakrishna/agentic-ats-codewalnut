package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** PIPE-43: the Google account the Autopilot sends email and Meet invites from (refresh token, encrypted). */
@Entity
@Table(name = "autopilot_account")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class AutopilotAccount extends CompanyOwned {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "refresh_token", nullable = false, columnDefinition = "TEXT")
    private String refreshToken;

    @Column(name = "connected_by", nullable = false, length = 254)
    private String connectedBy;

    @Column(name = "connected_at", nullable = false)
    private Instant connectedAt;

    /** PIPE-50: granted gmail.readonly, so the Autopilot may read this inbox. */
    @Column(name = "can_read", nullable = false)
    @lombok.Builder.Default
    private boolean canRead = false;

    /** INT-55: granted meetings.space.readonly, so the app may see who joined its Google Meet calls. */
    @Column(name = "can_see_meets", nullable = false)
    @lombok.Builder.Default
    private boolean canSeeMeets = false;
}
