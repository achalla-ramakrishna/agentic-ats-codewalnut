package com.codewalnut.ats.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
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

/** PIPE-68: someone who gets a daily update: a colleague who hears about everyone, or an agency that hears about the candidates it sent. */
@Entity
@Table(name = "update_recipient")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateRecipient extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 254)
    private String email;

    /** Emails with a comma between them; null: nobody is copied. */
    @Column(name = "copy_to", length = 2000)
    private String copyTo;

    /** Hears about all candidates; otherwise only about those whose agency this is. */
    @Column(nullable = false)
    private boolean everyone;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_by", nullable = false, length = 254)
    private String createdBy;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public List<String> copies() {
        return copyTo == null || copyTo.isBlank() ? List.of() : Arrays.asList(copyTo.split(","));
    }
}
