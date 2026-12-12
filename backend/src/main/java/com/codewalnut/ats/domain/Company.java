package com.codewalnut.ats.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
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

/**
 * A customer of the platform, such as CodeWalnut (ADR-0034). Not company-owned itself: it is the owner. Its
 * modules decide what its members can use; its Google domains decide who signs in as its staff.
 */
@Entity
@Table(name = "company")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Company {

    @Id
    private UUID id;

    @Column(nullable = false, length = 200)
    private String name;

    /** Lower-case, URL-safe and unique, e.g. "codewalnut". */
    @Column(nullable = false, unique = true, length = 60)
    private String slug;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CompanyStatus status = CompanyStatus.ACTIVE;

    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "company_module", joinColumns = @JoinColumn(name = "company_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "module", nullable = false, length = 30)
    private Set<ProductModule> modules = new HashSet<>();

    /** Google Workspace domains whose people sign in as this company's staff, e.g. "codewalnut.com". */
    @Builder.Default
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "company_domain", joinColumns = @JoinColumn(name = "company_id"))
    @Column(name = "domain", nullable = false, length = 253)
    private Set<String> domains = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public Set<ProductModule> modulesView() {
        return modules.isEmpty() ? EnumSet.noneOf(ProductModule.class) : EnumSet.copyOf(modules);
    }

    public boolean isActive() {
        return status == CompanyStatus.ACTIVE;
    }

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
