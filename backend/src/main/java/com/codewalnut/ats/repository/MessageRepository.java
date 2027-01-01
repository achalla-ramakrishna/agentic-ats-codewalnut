package com.codewalnut.ats.repository;

import com.codewalnut.ats.domain.Message;
import com.codewalnut.ats.domain.MessageAuthorType;
import com.codewalnut.ats.domain.MessageChannel;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Append-only: no update or delete methods are used. */
public interface MessageRepository extends JpaRepository<Message, UUID> {

    List<Message> findByApplicationIdAndChannelOrderByCreatedAtAsc(UUID applicationId, MessageChannel channel);

    List<Message> findByChannelInOrderByCreatedAtDesc(java.util.Collection<MessageChannel> channels, Pageable pageable);

    long countByApplicationIdAndChannelAndAuthorTypeAndCreatedAtAfter(
            UUID applicationId, MessageChannel channel, MessageAuthorType authorType, Instant after);

    long countByApplicationIdAndChannelAndAuthorType(UUID applicationId, MessageChannel channel, MessageAuthorType authorType);

    boolean existsByEmailMessageId(String emailMessageId);

    boolean existsByWhatsappMessageId(String whatsappMessageId);

    /** The candidate's latest WhatsApp message on this application, for WhatsApp's 24-hour reply window. */
    java.util.Optional<Message> findFirstByApplicationIdAndAuthorTypeAndWhatsappStatusOrderByCreatedAtDesc(
            UUID applicationId, MessageAuthorType authorType, String whatsappStatus);

    /** Delivery receipts only change the status column; the message itself stays as written. */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value =
            "UPDATE message SET whatsapp_status = :status WHERE whatsapp_message_id = :id AND author_type = 'STAFF'")
    int updateWhatsappStatus(@org.springframework.data.repository.query.Param("id") String whatsappMessageId,
            @org.springframework.data.repository.query.Param("status") String status);

    List<Message> findByApplicationIdInAndChannel(java.util.Collection<UUID> applicationIds, MessageChannel channel);

    List<Message> findByApplicationIdOrderByCreatedAtAsc(UUID applicationId);

    /** PIPE-62: the last message to or from each of these people, about any opening: [candidateId, Instant]. */
    @org.springframework.data.jpa.repository.Query("select a.candidate.id, max(m.createdAt) from Message m join m.application a"
            + " where a.candidate.id in :candidateIds and m.channel = com.codewalnut.ats.domain.MessageChannel.CANDIDATE group by a.candidate.id")
    List<Object[]> lastInTouch(@org.springframework.data.repository.query.Param("candidateIds") java.util.Collection<UUID> candidateIds);

    /** When each candidate in an opening was last emailed by staff: rows of [applicationId, Instant]. */
    @org.springframework.data.jpa.repository.Query("select m.application.id, max(m.createdAt) from Message m"
            + " where m.application.job.id = :jobId and m.emailed = true and m.channel = com.codewalnut.ats.domain.MessageChannel.CANDIDATE"
            + " and m.authorType = com.codewalnut.ats.domain.MessageAuthorType.STAFF group by m.application.id")
    List<Object[]> lastEmailedByJob(@org.springframework.data.repository.query.Param("jobId") UUID jobId);

    /** INT-61: when each of these candidates last wrote on their own page, about any opening: rows of [applicationId, Instant]. */
    @org.springframework.data.jpa.repository.Query("select a.id, max(m.createdAt) from Application a, Message m"
            + " where a.id in :applicationIds and m.application.candidate = a.candidate"
            + " and m.channel = com.codewalnut.ats.domain.MessageChannel.CANDIDATE"
            + " and m.authorType = com.codewalnut.ats.domain.MessageAuthorType.CANDIDATE group by a.id")
    List<Object[]> lastWritten(@org.springframework.data.repository.query.Param("applicationIds") java.util.Collection<UUID> applicationIds);

    /** When staff last emailed each of these candidates, about any opening: rows of [applicationId, Instant]. */
    @org.springframework.data.jpa.repository.Query("select a.id, max(m.createdAt) from Application a, Message m"
            + " where a.id in :applicationIds and m.application.candidate = a.candidate and m.emailed = true"
            + " and m.channel = com.codewalnut.ats.domain.MessageChannel.CANDIDATE"
            + " and m.authorType = com.codewalnut.ats.domain.MessageAuthorType.STAFF group by a.id")
    List<Object[]> lastEmailed(@org.springframework.data.repository.query.Param("applicationIds") java.util.Collection<UUID> applicationIds);
}
