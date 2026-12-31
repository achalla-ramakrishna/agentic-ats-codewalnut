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
import java.util.UUID;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/** One message in an application's conversation. Append-only (only the WhatsApp delivery status changes). */
@Entity
@Immutable
@Table(name = "message")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class Message extends CompanyOwned {

    @Id
    @UuidGenerator
    private UUID id;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MessageChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "author_type", nullable = false, length = 20)
    private MessageAuthorType authorType;

    @Column(name = "author_email", nullable = false, length = 254)
    private String authorEmail;

    @Column(name = "author_name", length = 200)
    private String authorName;

    @Column(length = 300)
    private String subject;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String body;

    @Column(nullable = false)
    private boolean emailed;

    /** The template a staff message was written from, e.g. resume_request (PIPE-23); null when written freely. */
    @Column(name = "template_key", length = 40)
    private String templateKey;

    @Column(name = "email_message_id", length = 255)
    private String emailMessageId;

    /** OPENED, SENT, DELIVERED, READ, FAILED or RECEIVED; null when WhatsApp wasn't used. */
    @Column(name = "whatsapp_status", length = 20)
    private String whatsappStatus;

    @Column(name = "whatsapp_message_id", length = 255)
    private String whatsappMessageId;

    /** MSG-29: the colleagues a team message was sent to: lower-case emails, comma separated; null for nobody. */
    @Column(name = "sent_to", length = 2600)
    private String sentTo;

    /** ASK-13: on an answer by Scout, the Ask conversation with the actions it prepared. */
    @Column(name = "ask_conversation_id")
    private UUID askConversationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public java.util.List<String> sentTo() {
        return sentTo == null || sentTo.isBlank() ? java.util.List.of() : java.util.List.of(sentTo.split(","));
    }

    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
    }
}
