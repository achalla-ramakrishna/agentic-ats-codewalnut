package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.UuidGenerator;

/**
 * A person who signs in as staff: one Google identity across the platform. Which companies they belong to and
 * the roles they hold in each live in {@link CompanyMember} (ADR-0035); their capabilities in a company are the
 * union of their roles there.
 */
@Entity
@Table(name = "app_user")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AppUser {

    @Id
    @UuidGenerator
    private UUID id;

    /** Always stored lower-case; the sign-in identity. */
    @Column(nullable = false, unique = true, length = 254)
    private String email;

    @Column(length = 200)
    private String name;

    /** Google's stable subject id, recorded on first Google sign-in. */
    @Column(name = "google_subject", length = 255)
    private String googleSubject;

    @Builder.Default
    @Column(nullable = false)
    private boolean active = true;

    /**
     * The roles this person holds in the company of the current request, filled in from their membership by
     * {@code CurrentUserService} and {@code Members}; not stored here (ADR-0035). Empty on a freshly loaded user.
     */
    @Builder.Default
    @Transient
    private Set<Role> roles = new HashSet<>();

    /** Runs the platform itself: companies and their modules (ADR-0034). Not a company role. */
    @Builder.Default
    @Column(name = "platform_admin", nullable = false)
    private boolean platformAdmin = false;

    /** The company this person last worked in, chosen again at their next sign-in. */
    @Column(name = "last_company_id")
    private UUID lastCompanyId;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Set<Role> rolesView() {
        return roles.isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(roles);
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
